package com.sahayak.app.citizen;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Singleton repository for {@link AssistanceRequest} objects.
 * Persists all beneficiary requests and location data in Firebase Firestore collection "beneficiary_requests".
 * Uses real-time Firestore snapshot sync + explicit refresh so requests and updates appear immediately for both Citizens and Sanghas.
 */
public final class MockRequestRepository {

    private static final String TAG = "MockRequestRepo";
    private static final List<AssistanceRequest> requests = new ArrayList<>();
    private static final List<RequestListListener> listeners = new CopyOnWriteArrayList<>();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static ListenerRegistration snapshotRegistration;

    public interface RequestListListener {
        void onRequestsUpdated();
    }

    static {
        // Start real-time Firestore sync on startup
        startRealtimeSync();
    }

    public static void addListener(RequestListListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public static void removeListener(RequestListListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    private static void notifyListeners() {
        mainHandler.post(() -> {
            for (RequestListListener listener : listeners) {
                listener.onRequestsUpdated();
            }
        });
    }

    public static synchronized void startRealtimeSync() {
        if (snapshotRegistration != null) return;
        try {
            snapshotRegistration = FirebaseFirestore.getInstance()
                    .collection("beneficiary_requests")
                    .addSnapshotListener((query, error) -> {
                        if (error != null) {
                            Log.e(TAG, "Firestore beneficiary_requests listener failed: " + error.getMessage());
                            return;
                        }
                        if (query != null) {
                            applySnapshot(query);
                        }
                    });
        } catch (Exception e) {
            Log.e(TAG, "Error starting real-time sync: " + e.getMessage());
        }
    }

    public static void refreshFromFirestore(Runnable onComplete) {
        startRealtimeSync();
        try {
            FirebaseFirestore.getInstance()
                    .collection("beneficiary_requests")
                    .get()
                    .addOnSuccessListener(query -> {
                        applySnapshot(query);
                        if (onComplete != null) mainHandler.post(onComplete);
                    })
                    .addOnFailureListener(e -> {
                        Log.e(TAG, "Failed to refresh beneficiary_requests: " + e.getMessage());
                        if (onComplete != null) mainHandler.post(onComplete);
                    });
        } catch (Exception e) {
            Log.e(TAG, "Error in refreshFromFirestore: " + e.getMessage());
            if (onComplete != null) mainHandler.post(onComplete);
        }
    }

    private static void applySnapshot(QuerySnapshot query) {
        if (query == null) return;
        synchronized (MockRequestRepository.class) {
            for (QueryDocumentSnapshot doc : query) {
                AssistanceRequest r = doc.toObject(AssistanceRequest.class);
                if (r == null) continue;
                if (r.requestId == null || r.requestId.trim().isEmpty()) {
                    r.requestId = doc.getId();
                }
                if ("REQ-DEMO-INIT".equalsIgnoreCase(r.requestId)) {
                    continue;
                }
                boolean found = false;
                for (int i = 0; i < requests.size(); i++) {
                    if (Objects.equals(requests.get(i).requestId, r.requestId)) {
                        requests.set(i, r);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    requests.add(0, r);
                }
            }
            requests.sort((a, b) -> Long.compare(b.createdAt, a.createdAt));
        }
        Log.d(TAG, "Synced " + query.size() + " requests from Firestore beneficiary_requests.");
        notifyListeners();
    }

    private MockRequestRepository() {}

    // Response timeout: 1 minute (60 seconds)
    private static final long RESPONSE_TIMEOUT_MS = 60L * 1000L;
    private static boolean isCheckingTimeouts = false;

    /**
     * Checks if any assigned or pending request has exceeded the response timeout period (1 minute).
     * If timed out, automatically marks it as rejected due to timeout and cascades forwarding to the next nearest approved Sangha.
     */
    public static synchronized void checkTimeouts() {
        if (isCheckingTimeouts) return;
        isCheckingTimeouts = true;
        try {
            long now = System.currentTimeMillis();
            for (AssistanceRequest r : requests) {
                if (r == null || r.requestId == null) continue;
                if (RequestStatus.ASSIGNED.equalsIgnoreCase(r.status) || RequestStatus.SUBMITTED.equalsIgnoreCase(r.status)) {
                    long referenceTime = r.lastForwardedAt > 0 ? r.lastForwardedAt : (r.assignedAt > 0 ? r.assignedAt : r.createdAt);
                    if (now - referenceTime > RESPONSE_TIMEOUT_MS) {
                        r.lastForwardedAt = now;
                        updateStatus(r.requestId, RequestStatus.REJECTED, "Timeout: No response from Sangha within specified time (1 minute).");
                    }
                }
            }
        } finally {
            isCheckingTimeouts = false;
        }
    }

    /**
     * Returns all requests in the repository, after checking for response timeouts.
     */
    public static synchronized List<AssistanceRequest> getAllRequests() {
        checkTimeouts();
        List<AssistanceRequest> clean = new ArrayList<>();
        for (AssistanceRequest r : requests) {
            if (r != null) clean.add(r);
        }
        return clean;
    }

    /**
     * Returns all requests submitted by a specific citizen, after checking for response timeouts.
     */
    public static synchronized List<AssistanceRequest> getMine(String citizenId) {
        checkTimeouts();
        List<AssistanceRequest> result = new ArrayList<>();
        for (AssistanceRequest r : requests) {
            if (r == null) continue;
            if (citizenId == null || Objects.equals(citizenId, r.citizenId) || r.citizenId == null || r.citizenId.isEmpty()) {
                if (!result.contains(r)) {
                    result.add(r);
                }
            }
        }
        return result;
    }

    /**
     * Returns the request with the given ID, or null if not found, after checking for response timeouts.
     */
    public static synchronized AssistanceRequest getById(String requestId) {
        checkTimeouts();
        if (requestId == null) return null;
        for (AssistanceRequest r : requests) {
            if (r == null) continue;
            if (Objects.equals(requestId, r.requestId)) return r;
        }
        return null;
    }

    /**
     * Submits a new {@link AssistanceRequest}, assigns a request ID, persists to Firebase Firestore collection "beneficiary_requests",
     * and automatically routes it to the geographically nearest eligible and admin-approved Sangha.
     */
    public static synchronized AssistanceRequest submit(AssistanceRequest request) {
        if (request.requestId == null || request.requestId.isEmpty()) {
            request.requestId = "REQ-" + java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
                    + "-" + String.format(java.util.Locale.US, "%04d", requests.size() + 1);
        }
        request.status = RequestStatus.ASSIGNED;
        request.createdAt = System.currentTimeMillis();
        request.updatedAt = System.currentTimeMillis();
        request.assignedAt = System.currentTimeMillis();
        if (request.rejectedSanghaIds == null) {
            request.rejectedSanghaIds = new ArrayList<>();
        }
        if (request.assignmentHistory == null) {
            request.assignmentHistory = new ArrayList<>();
        }

        com.sahayak.app.data.SanghaRepository.getInstance().refreshFromFirebase();
        SanghaLocationRouter.SanghaMatchResult match = SanghaLocationRouter.findNearestEligibleSangha(request, request.rejectedSanghaIds);
        if (match != null) {
            request.assignedSanghaId = match.sanghaId;
            request.assignedSanghaName = match.sanghaName;
            request.status = RequestStatus.ASSIGNED;
            request.assignmentHistory.add("Assigned to " + match.sanghaName + " (" + String.format(java.util.Locale.US, "%.1f", match.distanceKm) + " km)");
        } else {
            request.assignedSanghaId = null;
            request.assignedSanghaName = "No Organization Available";
            request.status = RequestStatus.SUBMITTED;
            request.assignmentHistory.add("No nearby eligible Organization available.");
        }

        requests.add(0, request);
        notifyListeners();

        // Save complete beneficiary details and location info to Firebase Firestore collection "beneficiary_requests"
        try {
            FirebaseFirestore.getInstance()
                    .collection("beneficiary_requests")
                    .document(request.requestId)
                    .set(request)
                    .addOnSuccessListener(unused -> Log.d(TAG, "Submitted beneficiary request successfully saved to Firestore: " + request.requestId))
                    .addOnFailureListener(e -> Log.e(TAG, "Failed to save submitted beneficiary request to Firestore: " + e.getMessage()));
        } catch (Exception e) {
            Log.e(TAG, "Exception saving submitted beneficiary request to Firestore: " + e.getMessage());
        }

        return request;
    }

    /**
     * Increments the {@link AssistanceRequest#raisedAmount} of a request by the given amount.
     */
    public static synchronized void addRaisedAmount(String requestId, double amount) {
        AssistanceRequest request = getById(requestId);
        if (request != null) {
            request.raisedAmount += amount;
            request.updatedAt = System.currentTimeMillis();
            try {
                FirebaseFirestore.getInstance()
                        .collection("beneficiary_requests")
                        .document(requestId)
                        .set(request)
                        .addOnSuccessListener(unused -> Log.d(TAG, "Updated raisedAmount in Firestore for: " + requestId))
                        .addOnFailureListener(e -> Log.e(TAG, "Failed to update raisedAmount in Firestore: " + e.getMessage()));
            } catch (Exception e) {
                Log.e(TAG, "Exception updating raisedAmount in Firestore: " + e.getMessage());
            }
        }
    }

    /**
     * Updates the status and rejection reason of a request.
     * If rejected, automatically forwards the request to the next nearest eligible Sangha and saves history to Firestore.
     */
    public static synchronized void updateStatus(String requestId, String status, String note) {
        AssistanceRequest request = getById(requestId);
        if (request != null) {
            if (RequestStatus.REJECTED.equalsIgnoreCase(status)) {
                // Record current assigned Sangha as rejected
                if (request.assignedSanghaId != null && !request.rejectedSanghaIds.contains(request.assignedSanghaId)) {
                    request.rejectedSanghaIds.add(request.assignedSanghaId);
                }
                request.forwardingAttempts++;
                request.lastForwardedAt = System.currentTimeMillis();

                com.sahayak.app.data.SanghaRepository.getInstance().refreshFromFirebase();
                SanghaLocationRouter.SanghaMatchResult nextMatch = SanghaLocationRouter.findNearestEligibleSangha(request, request.rejectedSanghaIds);
                if (nextMatch != null) {
                    String prevName = request.assignedSanghaName;
                    request.assignedSanghaId = nextMatch.sanghaId;
                    request.assignedSanghaName = nextMatch.sanghaName;
                    request.status = RequestStatus.ASSIGNED;
                    request.rejectionReason = "Rejected by " + prevName + (note != null && !note.isEmpty() ? ": " + note : "");
                    if (request.assignmentHistory == null) request.assignmentHistory = new ArrayList<>();
                    request.assignmentHistory.add("Forwarded to " + nextMatch.sanghaName + " (" + String.format(java.util.Locale.US, "%.1f", nextMatch.distanceKm) + " km) after rejection.");
                } else {
                    // No eligible Organizations remain
                    request.status = "No Organization Available";
                    request.assignedSanghaId = null;
                    request.assignedSanghaName = "No Eligible Organization Available";
                    if (note != null) {
                        request.rejectionReason = note;
                    }
                    if (request.assignmentHistory == null) request.assignmentHistory = new ArrayList<>();
                    request.assignmentHistory.add("All eligible Organizations rejected this request.");
                }
            } else {
                request.status = status;
                if (note != null) {
                    request.rejectionReason = note;
                }
            }
            request.updatedAt = System.currentTimeMillis();
            notifyListeners();

            // Persist status update and assignment/forwarding history to Firebase Firestore collection "beneficiary_requests"
            try {
                FirebaseFirestore.getInstance()
                        .collection("beneficiary_requests")
                        .document(requestId)
                        .set(request)
                        .addOnSuccessListener(unused -> Log.d(TAG, "Updated request status in Firestore: " + requestId))
                        .addOnFailureListener(e -> Log.e(TAG, "Failed to update request in Firestore: " + e.getMessage()));
            } catch (Exception e) {
                Log.e(TAG, "Exception updating request status in Firestore: " + e.getMessage());
            }
        }
    }
}
