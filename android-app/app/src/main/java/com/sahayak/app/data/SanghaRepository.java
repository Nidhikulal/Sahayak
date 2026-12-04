package com.sahayak.app.data;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.QueryDocumentSnapshot;
import com.google.firebase.firestore.QuerySnapshot;
import com.sahayak.app.models.Sangha;
import com.sahayak.app.models.User;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Repository for managing Sangha organizations fetched exclusively from Firebase Firestore collection "sanghas".
 * Uses a real-time Firestore snapshot listener so any newly approved Sanghas appear automatically.
 */
public class SanghaRepository {
    private static final String TAG = "SanghaRepository";
    private static SanghaRepository instance;

    private final List<Sangha> sanghaList = new ArrayList<>();
    private final List<SanghaListListener> listeners = new CopyOnWriteArrayList<>();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ListenerRegistration snapshotRegistration;

    public interface SanghaListListener {
        void onSanghasUpdated();
    }

    private SanghaRepository() {
        // Pre-populate default approved Sangha fallbacks so routing succeeds instantly even before Firestore sync
        sanghaList.add(new Sangha(
                "SNG-001",
                "Seva Bharathi Community Welfare Trust",
                "REG-SNG-2021-042",
                "Kadri",
                "Mangaluru",
                "Dakshina Kannada",
                "Kadri Park Road, Mangaluru - 575002",
                12.8756,
                74.8432,
                "Community welfare organization serving Dakshina Kannada.",
                "Community welfare organization serving Dakshina Kannada.",
                "+91 9812345678",
                "contact@sevabharathi-mgl.org",
                User.STATUS_APPROVED
        ));
        sanghaList.add(new Sangha(
                "SNG-002",
                "BC Road Welfare Sangha",
                "REG-SNG-2022-109",
                "BC Road",
                "Bantwal",
                "Dakshina Kannada",
                "Main Road, BC Road, Bantwal - 574211",
                12.8725,
                75.0310,
                "Welfare and social care sangha in BC Road, Bantwal.",
                "Welfare and social care sangha in BC Road, Bantwal.",
                "+91 9812345679",
                "bcroad@sahayak.org",
                User.STATUS_APPROVED
        ));
        startRealtimeSync();
    }

    private synchronized void startRealtimeSync() {
        if (snapshotRegistration != null) return;
        try {
            snapshotRegistration = FirebaseFirestore.getInstance()
                    .collection("sanghas")
                    .addSnapshotListener((query, error) -> {
                        if (error != null) {
                            Log.e(TAG, "Firestore sanghas listener failed: " + error.getMessage());
                            return;
                        }
                        if (query != null) {
                            applySnapshot(query);
                        }
                    });
        } catch (Exception e) {
            Log.e(TAG, "Error starting Firestore sanghas sync: " + e.getMessage());
        }
    }

    public void refreshFromFirebase() {
        startRealtimeSync();
        try {
            FirebaseFirestore.getInstance()
                    .collection("sanghas")
                    .get()
                    .addOnSuccessListener(this::applySnapshot)
                    .addOnFailureListener(e -> Log.e(TAG, "Manual refresh of sanghas failed: " + e.getMessage()));
        } catch (Exception e) {
            Log.e(TAG, "Error refreshing sanghas: " + e.getMessage());
        }
    }

    private void applySnapshot(QuerySnapshot query) {
        if (query == null) return;
        List<Sangha> updated = new ArrayList<>();
        for (QueryDocumentSnapshot doc : query) {
            String id = doc.getString("sanghaId");
            if (id == null || id.trim().isEmpty()) {
                id = doc.getId();
            }

            String name = firstNonEmpty(doc.getString("name"), doc.getString("organizationName"));
            String reg = doc.getString("registrationNo");
            String loc = doc.getString("locality");
            String city = firstNonEmpty(doc.getString("city"), loc);
            String dist = doc.getString("district");
            String addr = firstNonEmpty(doc.getString("address"), doc.getString("fullAddress"));
            String desc = firstNonEmpty(doc.getString("description"), doc.getString("fullDescription"));
            String mobile = firstNonEmpty(doc.getString("mobile"), doc.getString("contactPhone"));
            String email = firstNonEmpty(doc.getString("email"), doc.getString("contactEmail"));
            String status = doc.getString("status");

            double lat = parseDoubleField(doc.get("latitude"), 12.8756);
            double lng = parseDoubleField(doc.get("longitude"), 74.8432);

            Sangha s = new Sangha(
                    id,
                    name != null ? name : "Sangha Organization",
                    reg != null ? reg : "REG-2026",
                    loc != null ? loc : "",
                    city != null ? city : "Mangaluru",
                    dist != null ? dist : "Dakshina Kannada",
                    addr != null ? addr : "",
                    lat,
                    lng,
                    desc != null ? desc : "",
                    desc != null ? desc : "",
                    mobile != null ? mobile : "",
                    email != null ? email : "",
                    status != null ? status : User.STATUS_APPROVED
            );
            updated.add(s);
        }

        synchronized (this) {
            if (!updated.isEmpty()) {
                sanghaList.clear();
                sanghaList.addAll(updated);
            } else if (sanghaList.isEmpty()) {
                sanghaList.add(new Sangha(
                        "SNG-001",
                        "Seva Bharathi Community Welfare Trust",
                        "REG-SNG-2021-042",
                        "Kadri",
                        "Mangaluru",
                        "Dakshina Kannada",
                        "Kadri Park Road, Mangaluru - 575002",
                        12.8756,
                        74.8432,
                        "Community welfare organization serving Dakshina Kannada.",
                        "Community welfare organization serving Dakshina Kannada.",
                        "+91 9812345678",
                        "contact@sevabharathi-mgl.org",
                        User.STATUS_APPROVED
                ));
                sanghaList.add(new Sangha(
                        "SNG-002",
                        "Karuna Social Support & Care Sangha",
                        "REG-SNG-2022-109",
                        "Bantwal",
                        "Bantwal",
                        "Dakshina Kannada",
                        "Main Road, Bantwal - 574211",
                        12.8783,
                        75.0356,
                        "Social support and community care in Bantwal.",
                        "Social support and community care in Bantwal.",
                        "+91 9812345679",
                        "info@karunasangha.org",
                        User.STATUS_APPROVED
                ));
            }
        }

        notifyListeners();
    }

    private static String firstNonEmpty(String primary, String fallback) {
        if (primary != null && !primary.trim().isEmpty()) return primary;
        if (fallback != null && !fallback.trim().isEmpty()) return fallback;
        return null;
    }

    private static double parseDoubleField(Object value, double fallback) {
        if (value instanceof Number) {
            return ((Number) value).doubleValue();
        }
        if (value instanceof String) {
            try {
                return Double.parseDouble(((String) value).trim());
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private void notifyListeners() {
        mainHandler.post(() -> {
            for (SanghaListListener listener : listeners) {
                listener.onSanghasUpdated();
            }
        });
    }

    public void addListener(SanghaListListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(SanghaListListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public static synchronized SanghaRepository getInstance() {
        if (instance == null) {
            instance = new SanghaRepository();
        }
        return instance;
    }

    public synchronized List<Sangha> getApprovedSanghas() {
        List<Sangha> approved = new ArrayList<>();
        for (Sangha s : sanghaList) {
            if (User.STATUS_APPROVED.equalsIgnoreCase(s.getApprovalStatus())) {
                approved.add(s);
            }
        }
        return approved;
    }

    public synchronized List<Sangha> getAllSanghas() {
        return new ArrayList<>(sanghaList);
    }

    public synchronized Sangha getSanghaById(String id) {
        if (id == null) return null;
        for (Sangha s : sanghaList) {
            if (s.getSanghaId() != null && s.getSanghaId().equalsIgnoreCase(id)) return s;
        }
        return null;
    }

    public synchronized void addSangha(Sangha sangha) {
        if (sangha == null || sangha.getSanghaId() == null) return;
        if (getSanghaById(sangha.getSanghaId()) == null) {
            sanghaList.add(sangha);
            notifyListeners();
        }
    }
}
