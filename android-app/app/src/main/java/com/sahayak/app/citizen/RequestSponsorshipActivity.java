package com.sahayak.app.citizen;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButton;
import com.sahayak.app.R;
import com.sahayak.app.sangha.data.SanghaDataRepository;

import java.util.ArrayList;
import java.util.List;

public class RequestSponsorshipActivity extends AppCompatActivity {

    private String sanghaId;
    private RecyclerView rvRequests;
    private RequestAdapter adapter;
    private TextView tvEmptyState;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_request_sponsorship);

        sanghaId = getIntent().getStringExtra("SANGHA_ID");
        if (sanghaId == null) sanghaId = "SNG-001";

        View btnBack = findViewById(R.id.btnBack);
        if (btnBack != null) {
            btnBack.setOnClickListener(v -> finish());
        }

        tvEmptyState = findViewById(R.id.tvEmptyState);
        rvRequests = findViewById(R.id.rvRequests);
        if (rvRequests != null) {
            rvRequests.setLayoutManager(new LinearLayoutManager(this));
            adapter = new RequestAdapter(new ArrayList<>());
            rvRequests.setAdapter(adapter);
        }

        loadRequests();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        sanghaId = intent.getStringExtra("SANGHA_ID");
        if (sanghaId == null) sanghaId = "SNG-001";
        loadRequests();
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadRequests();
    }

    private void loadRequests() {
        List<AssistanceRequest> allAssigned = SanghaDataRepository.getInstance().getAssignedRequests(sanghaId);
        List<AssistanceRequest> acceptedRequests = new ArrayList<>();
        if (allAssigned != null) {
            for (AssistanceRequest r : allAssigned) {
                if (r != null && r.status != null && !RequestStatus.REJECTED.equalsIgnoreCase(r.status)
                        && !"No Sangha Available".equalsIgnoreCase(r.status)
                        && !"No Organization Available".equalsIgnoreCase(r.status)) {
                    acceptedRequests.add(r);
                }
            }
        }

        if (adapter != null) {
            adapter.updateList(acceptedRequests);
        }
        if (tvEmptyState != null && rvRequests != null) {
            if (acceptedRequests.isEmpty()) {
                tvEmptyState.setVisibility(View.VISIBLE);
                rvRequests.setVisibility(View.GONE);
            } else {
                tvEmptyState.setVisibility(View.GONE);
                rvRequests.setVisibility(View.VISIBLE);
            }
        }
    }

    private class RequestAdapter extends RecyclerView.Adapter<RequestAdapter.ViewHolder> {
        private final List<AssistanceRequest> list;

        RequestAdapter(List<AssistanceRequest> list) {
            this.list = list != null ? list : new ArrayList<>();
        }

        void updateList(List<AssistanceRequest> newList) {
            list.clear();
            if (newList != null) {
                list.addAll(newList);
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_request_sponsorship_card, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            AssistanceRequest r = list.get(position);
            if (r == null) return;

            if (holder.tvRequestId != null) {
                holder.tvRequestId.setText(r.requestId != null ? r.requestId : "REQ-2026-0001");
            }
            if (holder.tvBeneficiaryName != null) {
                String bName = r.beneficiaryName != null ? r.beneficiaryName : "Beneficiary";
                String gender = r.gender != null ? r.gender : "";
                holder.tvBeneficiaryName.setText(bName + " (" + r.age + " yrs" + (!gender.isEmpty() ? ", " + gender : "") + ")");
            }
            if (holder.tvCategory != null) {
                holder.tvCategory.setText("Category: " + (r.assistanceType != null ? r.assistanceType : "General"));
            }
            if (holder.tvDescription != null) {
                holder.tvDescription.setText(r.description != null ? r.description : "No description provided.");
            }
            if (holder.tvLocation != null) {
                holder.tvLocation.setText("Location: " + r.getFormattedAddress());
            }

            if (holder.btnSponsorNow != null) {
                holder.btnSponsorNow.setOnClickListener(v -> {
                    Intent intent = new Intent(RequestSponsorshipActivity.this, DonationActivity.class);
                    intent.putExtra("SANGHA_ID", sanghaId);
                    intent.putExtra("CONTRIBUTION_TYPE", "REQUEST_SPECIFIC");
                    intent.putExtra("REQUEST_ID", r.requestId != null ? r.requestId : "REQ-2026-0001");
                    startActivity(intent);
                });
            }
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvRequestId, tvBeneficiaryName, tvCategory, tvDescription, tvLocation;
            MaterialButton btnSponsorNow;

            ViewHolder(View itemView) {
                super(itemView);
                tvRequestId = itemView.findViewById(R.id.tvRequestId);
                tvBeneficiaryName = itemView.findViewById(R.id.tvBeneficiaryName);
                tvCategory = itemView.findViewById(R.id.tvCategory);
                tvDescription = itemView.findViewById(R.id.tvDescription);
                tvLocation = itemView.findViewById(R.id.tvLocation);
                btnSponsorNow = itemView.findViewById(R.id.btnSponsorNow);
            }
        }
    }
}
