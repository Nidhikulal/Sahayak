package com.sahayak.app.sangha;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sahayak.app.R;
import com.sahayak.app.citizen.AssistanceRequest;
import com.sahayak.app.citizen.MockRequestRepository;
import com.sahayak.app.citizen.RequestDetailsActivity;
import com.sahayak.app.citizen.RequestStatus;
import com.sahayak.app.sangha.data.SanghaDataRepository;
import com.sahayak.app.sangha.data.SanghaRepositoryInterface;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SanghaRequestsActivity extends AppCompatActivity {

    private static final String TAG = "SanghaRequestsActivity";
    private String sanghaId, filterType, dialogTitle;
    private RecyclerView rvRequests;
    private View layoutEmpty;
    private TextView tvTitle;

    private final MockRequestRepository.RequestListListener requestsListener = this::loadRequests;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_sangha_requests);

            sanghaId = getIntent().getStringExtra("SANGHA_ID");
            if (sanghaId == null || sanghaId.trim().isEmpty()) sanghaId = "SNG-001";

            filterType = getIntent().getStringExtra("FILTER_TYPE");
            if (filterType == null) filterType = "ALL";

            dialogTitle = getIntent().getStringExtra("DIALOG_TITLE");
            if (dialogTitle == null) dialogTitle = "Assigned Requests";

            tvTitle = findViewById(R.id.tvTitle);
            if (tvTitle != null) tvTitle.setText(dialogTitle);

            View btnBack = findViewById(R.id.btnBack);
            if (btnBack != null) {
                btnBack.setOnClickListener(v -> finish());
            }

            View btnRefresh = findViewById(R.id.btnRefresh);
            if (btnRefresh != null) {
                btnRefresh.setOnClickListener(v -> {
                    btnRefresh.setEnabled(false);
                    MockRequestRepository.refreshFromFirestore(() -> {
                        btnRefresh.setEnabled(true);
                        loadRequests();
                        Toast.makeText(SanghaRequestsActivity.this, "Requests refreshed", Toast.LENGTH_SHORT).show();
                    });
                });
            }

            rvRequests = findViewById(R.id.rvRequests);
            layoutEmpty = findViewById(R.id.layoutEmpty);
            if (rvRequests != null) {
                rvRequests.setLayoutManager(new LinearLayoutManager(this));
            }

            loadRequests();
        } catch (Exception e) {
            Log.e(TAG, "Error in onCreate: " + e.getMessage(), e);
            Toast.makeText(this, "Unable to load requests: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            finish();
        }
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
        MockRequestRepository.refreshFromFirestore(() -> {
            try {
                loadRequests();
            } catch (Exception e) {
                Log.e(TAG, "Error in onResume: " + e.getMessage());
            }
        });
    }

    private void loadRequests() {
        try {
            SanghaRepositoryInterface repo = SanghaDataRepository.getInstance();
            List<AssistanceRequest> allAssigned = repo != null ? repo.getAssignedRequests(sanghaId) : new ArrayList<>();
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
                if (layoutEmpty != null) layoutEmpty.setVisibility(View.VISIBLE);
                if (rvRequests != null) rvRequests.setVisibility(View.GONE);
            } else {
                if (layoutEmpty != null) layoutEmpty.setVisibility(View.GONE);
                if (rvRequests != null) {
                    rvRequests.setVisibility(View.VISIBLE);
                    rvRequests.setAdapter(new RequestAdapter(filtered));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error loading requests: " + e.getMessage(), e);
            Toast.makeText(this, "Error loading requests: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private class RequestAdapter extends RecyclerView.Adapter<RequestAdapter.ViewHolder> {
        private final List<AssistanceRequest> list;

        RequestAdapter(List<AssistanceRequest> list) {
            this.list = list != null ? list : new ArrayList<>();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_assistance_request, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            AssistanceRequest r = list.get(position);
            if (r == null) return;

            if (holder.tvRequestId != null) holder.tvRequestId.setText(r.requestId != null ? r.requestId : "REQ-2026-0001");
            if (holder.tvBeneficiaryName != null) holder.tvBeneficiaryName.setText(r.beneficiaryName != null ? r.beneficiaryName : "Beneficiary");
            if (holder.tvCategory != null) holder.tvCategory.setText((r.assistanceType != null ? r.assistanceType : "General") + " • " + (r.city != null ? r.city : "Local"));

            SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, yyyy", Locale.US);
            if (holder.tvDate != null) {
                holder.tvDate.setText(sdf.format(new Date(r.createdAt > 0 ? r.createdAt : System.currentTimeMillis())));
            }

            String statusLabel = RequestStatus.friendlyLabel(r.status);
            if (holder.tvStatusBadge != null) {
                holder.tvStatusBadge.setText(statusLabel.toUpperCase(Locale.US));

                int badgeColor;
                if (RequestStatus.UNDER_VERIFICATION.equals(r.status)) {
                    badgeColor = ContextCompat.getColor(SanghaRequestsActivity.this, R.color.status_verification);
                } else if (RequestStatus.VERIFIED.equals(r.status)) {
                    badgeColor = ContextCompat.getColor(SanghaRequestsActivity.this, R.color.status_verified);
                } else if (RequestStatus.IN_PROGRESS.equals(r.status)) {
                    badgeColor = ContextCompat.getColor(SanghaRequestsActivity.this, R.color.status_in_progress);
                } else if (RequestStatus.COMPLETED.equals(r.status)) {
                    badgeColor = ContextCompat.getColor(SanghaRequestsActivity.this, R.color.status_completed);
                } else if (RequestStatus.REJECTED.equals(r.status)) {
                    badgeColor = ContextCompat.getColor(SanghaRequestsActivity.this, R.color.status_rejected);
                } else {
                    badgeColor = ContextCompat.getColor(SanghaRequestsActivity.this, R.color.status_submitted);
                }
                holder.tvStatusBadge.setBackgroundColor(badgeColor);
            }

            if (holder.tvAssignedSangha != null) {
                holder.tvAssignedSangha.setVisibility(View.VISIBLE);
                if (r.assignedSanghaName != null && !r.assignedSanghaName.isEmpty()) {
                    holder.tvAssignedSangha.setText("Assigned Organization: " + r.assignedSanghaName);
                } else {
                    holder.tvAssignedSangha.setText("Awaiting Organization Assignment");
                }
            }

            if (holder.cardRequest != null) {
                holder.cardRequest.setOnClickListener(v -> {
                    try {
                        Intent intent = new Intent(SanghaRequestsActivity.this, RequestDetailsActivity.class);
                        intent.putExtra("REQUEST_ID", r.requestId);
                        intent.putExtra("IS_SANGHA", true);
                        startActivity(intent);
                    } catch (Exception e) {
                        Toast.makeText(SanghaRequestsActivity.this, "Unable to open request details: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            }
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            View cardRequest;
            TextView tvRequestId, tvStatusBadge, tvBeneficiaryName, tvCategory, tvDate, tvAssignedSangha;

            ViewHolder(View itemView) {
                super(itemView);
                cardRequest = itemView.findViewById(R.id.cardRequest);
                tvRequestId = itemView.findViewById(R.id.tvRequestId);
                tvStatusBadge = itemView.findViewById(R.id.tvStatusBadge);
                tvBeneficiaryName = itemView.findViewById(R.id.tvBeneficiaryName);
                tvCategory = itemView.findViewById(R.id.tvCategory);
                tvDate = itemView.findViewById(R.id.tvDate);
                tvAssignedSangha = itemView.findViewById(R.id.tvAssignedSangha);
            }
        }
    }
}
