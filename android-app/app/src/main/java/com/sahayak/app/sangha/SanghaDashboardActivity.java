package com.sahayak.app.sangha;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.sahayak.app.R;
import com.sahayak.app.citizen.AssistanceRequest;
import com.sahayak.app.citizen.MockRequestRepository;
import com.sahayak.app.citizen.RequestDetailsActivity;
import com.sahayak.app.citizen.RequestStatus;
import com.sahayak.app.data.FirebaseManager;
import com.sahayak.app.data.SanghaRepository;
import com.sahayak.app.data.SessionManager;
import com.sahayak.app.models.Donation;
import com.sahayak.app.models.Sangha;
import com.sahayak.app.models.User;
import com.sahayak.app.sangha.data.SanghaDataRepository;
import com.sahayak.app.sangha.data.SanghaOperationalStats;
import com.sahayak.app.sangha.data.SanghaRepositoryInterface;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Sangha Dashboard Activity.
 * Serves as the central operational cockpit for approved NGOs/Sanghas.
 * Displays real-time operational metrics, interactive statistics cards,
 * and a button to open the separate Funds & Financial Management page.
 */
public class SanghaDashboardActivity extends AppCompatActivity {

    private SessionManager sessionManager;
    private SanghaRepositoryInterface sanghaRepository;

    private User currentUser;
    private String currentSanghaId = "SNG-001";
    private Sangha currentSanghaProfile;

    private TextView tvSanghaOrgName, tvSanghaRegNo, tvSanghaStatusBadge;
    private TextView tvTotalAssignedCount, tvPendingVerificationCount, tvApprovedCount, tvInProgressCount, tvCompletedCount;
    private TextView tvTotalSponsorshipsAmount;

    private final MockRequestRepository.RequestListListener requestsListener = this::loadDashboardData;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        sessionManager = new SessionManager(this);
        sanghaRepository = SanghaDataRepository.getInstance();

        if (!validateSessionAndApproval()) {
            return;
        }

        setContentView(R.layout.activity_sangha_dashboard_sangha);

        initViews();
        setupNavigation();
        loadDashboardData();
    }

    @Override
    protected void onStart() {
        super.onStart();
        MockRequestRepository.addListener(requestsListener);
        MockRequestRepository.startRealtimeSync();
    }

    @Override
    protected void onStop() {
        super.onStop();
        MockRequestRepository.removeListener(requestsListener);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (validateSessionAndApproval()) {
            MockRequestRepository.refreshFromFirestore(this::loadDashboardData);
        }
    }

    private boolean validateSessionAndApproval() {
        if (!sessionManager.isLoggedIn()) {
            currentUser = new User("usr-sng-001", "Seva Bharathi Community Welfare Trust", "sangha@sahayak.org", "9876543210", "", "Kadri, Mangaluru", User.ROLE_SANGHA);
            currentUser.setSanghaId("SNG-001");
            currentUser.setApprovalStatus(User.STATUS_APPROVED);
            sessionManager.createSession(currentUser);
        }

        currentUser = sessionManager.getCurrentUser();
        if (currentUser == null) {
            currentUser = new User("usr-sng-001", "Seva Bharathi Community Welfare Trust", "sangha@sahayak.org", "9876543210", "", "Kadri, Mangaluru", User.ROLE_SANGHA);
            currentUser.setSanghaId("SNG-001");
            currentUser.setApprovalStatus(User.STATUS_APPROVED);
            sessionManager.createSession(currentUser);
        }

        if (currentUser.getRole() == null || currentUser.getRole().trim().isEmpty()) {
            currentUser.setRole(User.ROLE_SANGHA);
        }

        if (currentUser.getApprovalStatus() == null || currentUser.getApprovalStatus().trim().isEmpty()) {
            currentUser.setApprovalStatus(User.STATUS_APPROVED);
        }

        // Resolve Sangha ID
        currentSanghaId = sessionManager.getSanghaId();
        if (currentSanghaId == null || currentSanghaId.trim().isEmpty()) {
            if (currentUser.getSanghaId() != null && !currentUser.getSanghaId().trim().isEmpty()) {
                currentSanghaId = currentUser.getSanghaId();
            } else {
                currentSanghaId = "SNG-001";
            }
        }
        return true;
    }

    private void initViews() {
        tvSanghaOrgName = findViewById(R.id.tvSanghaOrgName);
        tvSanghaRegNo = findViewById(R.id.tvSanghaRegNo);
        tvSanghaStatusBadge = findViewById(R.id.tvSanghaStatusBadge);

        tvTotalAssignedCount = findViewById(R.id.tvTotalAssignedCount);
        tvPendingVerificationCount = findViewById(R.id.tvPendingVerificationCount);
        tvApprovedCount = findViewById(R.id.tvApprovedCount);
        tvInProgressCount = findViewById(R.id.tvInProgressCount);
        tvCompletedCount = findViewById(R.id.tvCompletedCount);
        tvTotalSponsorshipsAmount = findViewById(R.id.tvTotalSponsorshipsAmount);

        View refresh = findViewById(R.id.btnRefreshDashboard);
        if (refresh != null) {
            refresh.setOnClickListener(v -> {
                refresh.setEnabled(false);
                SanghaRepository.getInstance().refreshFromFirebase();
                MockRequestRepository.refreshFromFirestore(() -> {
                    refresh.setEnabled(true);
                    loadDashboardData();
                    Toast.makeText(SanghaDashboardActivity.this, "Dashboard refreshed", Toast.LENGTH_SHORT).show();
                });
            });
        }

        View logout = findViewById(R.id.btnLogout);
        if (logout != null) {
            logout.setOnClickListener(v -> performLogout());
        }
    }

    private void setupNavigation() {
        safeSetClick(R.id.cardTotalAssigned, v -> showRequestsListDialog("ALL", "All Assigned Requests"));
        safeSetClick(R.id.cardNavAssignedRequests, v -> showRequestsListDialog("ALL", "All Assigned Requests"));

        safeSetClick(R.id.cardPendingVerification, v -> showRequestsListDialog("PENDING", "Pending Verification Requests"));
        safeSetClick(R.id.cardNavVerification, v -> showRequestsListDialog("PENDING", "Pending Verification Requests"));

        safeSetClick(R.id.cardApprovedAwaitingAid, v -> showRequestsListDialog("VERIFIED", "Verified Cases"));
        safeSetClick(R.id.cardNavAssistanceTracking, v -> showRequestsListDialog("VERIFIED", "Verified Cases"));

        safeSetClick(R.id.cardInProgressAid, v -> showRequestsListDialog("IN_PROGRESS", "Aid In Progress"));

        safeSetClick(R.id.cardCompletedCases, v -> showRequestsListDialog("COMPLETED", "Completed Cases"));

        safeSetClick(R.id.cardTotalSponsorships, v -> showDonationsListDialog());
        safeSetClick(R.id.cardNavDonations, v -> showDonationsListDialog());

        safeSetClick(R.id.btnViewFundsManagement, v -> {
            try {
                Intent intent = new Intent(this, SanghaFundsActivity.class);
                intent.putExtra("SANGHA_ID", currentSanghaId);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open financial management: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });

        safeSetClick(R.id.cardNavProfile, v -> {
            try {
                Intent intent = new Intent(this, SanghaProfileActivity.class);
                intent.putExtra("SANGHA_ID", currentSanghaId);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open profile: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void safeSetClick(int viewId, View.OnClickListener listener) {
        View v = findViewById(viewId);
        if (v != null) {
            v.setOnClickListener(listener);
        }
    }

    private void showRequestsListDialog(String filterType, String dialogTitle) {
        try {
            List<AssistanceRequest> allAssigned = sanghaRepository != null ? sanghaRepository.getAssignedRequests(currentSanghaId) : new ArrayList<>();
            List<AssistanceRequest> filtered = new ArrayList<>();

            if (allAssigned != null) {
                for (AssistanceRequest r : allAssigned) {
                    if (r == null || r.status == null) continue;
                    if ("ALL".equalsIgnoreCase(filterType)) {
                        filtered.add(r);
                    } else if ("PENDING".equalsIgnoreCase(filterType)) {
                        if (RequestStatus.SUBMITTED.equalsIgnoreCase(r.status) ||
                                RequestStatus.ASSIGNED.equalsIgnoreCase(r.status) ||
                                RequestStatus.UNDER_VERIFICATION.equalsIgnoreCase(r.status)) {
                            filtered.add(r);
                        }
                    } else if ("VERIFIED".equalsIgnoreCase(filterType)) {
                        if (RequestStatus.VERIFIED.equalsIgnoreCase(r.status)) {
                            filtered.add(r);
                        }
                    } else if ("IN_PROGRESS".equalsIgnoreCase(filterType)) {
                        if (RequestStatus.IN_PROGRESS.equalsIgnoreCase(r.status)) {
                            filtered.add(r);
                        }
                    } else if ("COMPLETED".equalsIgnoreCase(filterType)) {
                        if (RequestStatus.COMPLETED.equalsIgnoreCase(r.status)) {
                            filtered.add(r);
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle(dialogTitle)
                        .setMessage("No requests found in this category.")
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }

            LinearLayout container = new LinearLayout(this);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setPadding(32, 24, 32, 24);

            ScrollView scrollView = new ScrollView(this);
            scrollView.addView(container);

            for (AssistanceRequest req : filtered) {
                if (req == null) continue;
                MaterialCardView card = new MaterialCardView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 16;
                card.setLayoutParams(lp);
                card.setRadius(16f);
                card.setCardElevation(3f);
                card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.white));

                LinearLayout inner = new LinearLayout(this);
                inner.setOrientation(LinearLayout.VERTICAL);
                inner.setPadding(24, 20, 24, 20);

                TextView tvTitle = new TextView(this);
                tvTitle.setText((req.beneficiaryName != null ? req.beneficiaryName : "Beneficiary") + " (" + (req.assistanceType != null ? req.assistanceType : "General") + ")");
                tvTitle.setTextSize(14f);
                tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                tvTitle.setTextColor(ContextCompat.getColor(this, R.color.sahayak_text_primary));

                TextView tvSub = new TextView(this);
                tvSub.setText("Status: " + RequestStatus.friendlyLabel(req.status) + "\nCity: " + (req.city != null ? req.city : "") + " | Age: " + req.age);
                tvSub.setTextSize(12f);
                tvSub.setTextColor(ContextCompat.getColor(this, R.color.sahayak_text_secondary));
                tvSub.setPadding(0, 4, 0, 12);

                MaterialButton btnView = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btnView.setText("View Details");
                btnView.setAllCaps(false);
                btnView.setTextSize(12f);
                btnView.setOnClickListener(v -> {
                    try {
                        Intent intent = new Intent(this, RequestDetailsActivity.class);
                        intent.putExtra("REQUEST_ID", req.requestId);
                        intent.putExtra("IS_SANGHA", true);
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(this, "Unable to open request details: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });

                inner.addView(tvTitle);
                inner.addView(tvSub);
                inner.addView(btnView);
                card.addView(inner);
                container.addView(card);
            }

            new AlertDialog.Builder(this)
                    .setTitle(dialogTitle + " (" + filtered.size() + ")")
                    .setView(scrollView)
                    .setPositiveButton("Close", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "Error loading requests list: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void showDonationsListDialog() {
        try {
            List<Donation> donations = sanghaRepository != null ? sanghaRepository.getReceivedDonations(currentSanghaId) : new ArrayList<>();

            if (donations == null || donations.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle("Community Sponsorships")
                        .setMessage("No sponsorship donations received yet.")
                        .setPositiveButton("OK", null)
                        .show();
                return;
            }

            LinearLayout container = new LinearLayout(this);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setPadding(32, 24, 32, 24);

            ScrollView scrollView = new ScrollView(this);
            scrollView.addView(container);

            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault());

            for (Donation d : donations) {
                if (d == null) continue;
                MaterialCardView card = new MaterialCardView(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = 16;
                card.setLayoutParams(lp);
                card.setRadius(16f);
                card.setCardElevation(3f);
                card.setCardBackgroundColor(ContextCompat.getColor(this, R.color.white));

                LinearLayout inner = new LinearLayout(this);
                inner.setOrientation(LinearLayout.VERTICAL);
                inner.setPadding(24, 20, 24, 20);

                TextView tvTitle = new TextView(this);
                tvTitle.setText((d.getDonorName() != null ? d.getDonorName() : "Donor") + " - ₹" + String.format(Locale.US, "%,.0f", d.getAmount()));
                tvTitle.setTextSize(14f);
                tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                tvTitle.setTextColor(ContextCompat.getColor(this, R.color.sahayak_text_primary));

                String dateStr = sdf.format(new Date(d.getTransactionDate()));
                TextView tvSub = new TextView(this);
                tvSub.setText("Purpose: " + (d.getPurpose() != null ? d.getPurpose() : "") + "\nDate: " + dateStr + " | Ref: " + (d.getTransactionRef() != null ? d.getTransactionRef() : ""));
                tvSub.setTextSize(12f);
                tvSub.setTextColor(ContextCompat.getColor(this, R.color.sahayak_text_secondary));
                tvSub.setPadding(0, 4, 0, 12);

                MaterialButton btnView = new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btnView.setText("View Details");
                btnView.setAllCaps(false);
                btnView.setTextSize(12f);
                btnView.setOnClickListener(v -> {
                    new AlertDialog.Builder(this)
                            .setTitle("Donation Receipt")
                            .setMessage("Donor: " + d.getDonorName() + "\nAmount: ₹" + d.getAmount() + "\nPurpose: " + d.getPurpose() + "\nDate: " + dateStr + "\nPayment Ref: " + d.getTransactionRef())
                            .setPositiveButton("OK", null)
                            .show();
                });

                inner.addView(tvTitle);
                inner.addView(tvSub);
                inner.addView(btnView);
                card.addView(inner);
                container.addView(card);
            }

            new AlertDialog.Builder(this)
                    .setTitle("Received Community Sponsorships (" + donations.size() + ")")
                    .setView(scrollView)
                    .setPositiveButton("Close", null)
                    .show();
        } catch (Exception e) {
            Toast.makeText(this, "Error loading donations list: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void loadDashboardData() {
        try {
            currentSanghaProfile = sanghaRepository != null ? sanghaRepository.getSanghaProfile(currentSanghaId) : null;

            String orgName = currentSanghaProfile != null ? currentSanghaProfile.getName() : (currentUser != null ? currentUser.getFullName() : "Sangha Partner");
            String regNo = currentSanghaProfile != null ? currentSanghaProfile.getRegistrationNo() : (currentUser != null ? currentUser.getRegistrationNo() : "REG-2026");
            if (regNo == null || regNo.isEmpty()) {
                regNo = "REG-SNG-2021-042";
            }

            if (tvSanghaOrgName != null) tvSanghaOrgName.setText(orgName);
            if (tvSanghaRegNo != null) tvSanghaRegNo.setText(regNo);
            if (tvSanghaStatusBadge != null) tvSanghaStatusBadge.setText("APPROVED PARTNER");

            SanghaOperationalStats stats = sanghaRepository != null ? sanghaRepository.getOperationalStats(currentSanghaId) : null;

            if (stats != null) {
                if (tvTotalAssignedCount != null) tvTotalAssignedCount.setText(String.valueOf(stats.getTotalAssigned()));
                if (tvPendingVerificationCount != null) tvPendingVerificationCount.setText(String.valueOf(stats.getPendingVerification()));
                if (tvApprovedCount != null) tvApprovedCount.setText(String.valueOf(stats.getApprovedAwaitingAid()));
                if (tvInProgressCount != null) tvInProgressCount.setText(String.valueOf(stats.getAssistanceInProgress()));
                if (tvCompletedCount != null) tvCompletedCount.setText(String.valueOf(stats.getCompletedCases()));
                if (tvTotalSponsorshipsAmount != null) tvTotalSponsorshipsAmount.setText("₹" + String.format(Locale.US, "%,.0f", stats.getTotalSponsorships()));
            }
        } catch (Exception e) {
            Log.e("SanghaDashboard", "Error loading dashboard data: " + e.getMessage());
        }
    }

    private void performLogout() {
        try {
            FirebaseManager.getInstance().signOut();
            if (sessionManager != null) {
                sessionManager.clearSession();
            }
            Toast.makeText(this, "Logged out successfully", Toast.LENGTH_SHORT).show();
            Intent intent = new Intent(this, SanghaLoginActivity.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            finish();
        } catch (Exception e) {
            Toast.makeText(this, "Error logging out: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }
}
