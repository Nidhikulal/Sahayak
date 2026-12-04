package com.sahayak.app.sangha;

import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.sahayak.app.R;
import com.sahayak.app.models.Donation;
import com.sahayak.app.sangha.data.SanghaDataRepository;
import com.sahayak.app.sangha.data.SanghaRepositoryInterface;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SanghaDonationsActivity extends AppCompatActivity {

    private static final String TAG = "SanghaDonationsActivity";
    private String sanghaId;
    private RecyclerView rvDonations;
    private View layoutEmpty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        try {
            setContentView(R.layout.activity_sangha_donations);

            sanghaId = getIntent().getStringExtra("SANGHA_ID");
            if (sanghaId == null || sanghaId.trim().isEmpty()) sanghaId = "SNG-001";

            View btnBack = findViewById(R.id.btnBack);
            if (btnBack != null) {
                btnBack.setOnClickListener(v -> finish());
            }

            rvDonations = findViewById(R.id.rvDonations);
            layoutEmpty = findViewById(R.id.layoutEmpty);
            if (rvDonations != null) {
                rvDonations.setLayoutManager(new LinearLayoutManager(this));
            }

            loadDonations();
        } catch (Exception e) {
            Log.e(TAG, "Error in onCreate: " + e.getMessage(), e);
            Toast.makeText(this, "Unable to load donations: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            loadDonations();
        } catch (Exception e) {
            Log.e(TAG, "Error in onResume: " + e.getMessage());
        }
    }

    private void loadDonations() {
        try {
            SanghaRepositoryInterface repo = SanghaDataRepository.getInstance();
            List<Donation> donations = repo != null ? repo.getReceivedDonations(sanghaId) : new ArrayList<>();

            if (donations == null || donations.isEmpty()) {
                if (layoutEmpty != null) layoutEmpty.setVisibility(View.VISIBLE);
                if (rvDonations != null) rvDonations.setVisibility(View.GONE);
            } else {
                if (layoutEmpty != null) layoutEmpty.setVisibility(View.GONE);
                if (rvDonations != null) {
                    rvDonations.setVisibility(View.VISIBLE);
                    rvDonations.setAdapter(new DonationAdapter(donations));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error loading donations: " + e.getMessage(), e);
            Toast.makeText(this, "Error loading donations: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private class DonationAdapter extends RecyclerView.Adapter<DonationAdapter.ViewHolder> {
        private final List<Donation> list;

        DonationAdapter(List<Donation> list) {
            this.list = list != null ? list : new ArrayList<>();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_donation_card, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            Donation d = list.get(position);
            if (d == null) return;

            if (holder.tvDonationId != null) holder.tvDonationId.setText(d.getDonationId() != null ? d.getDonationId() : "DON-2026-0001");
            if (holder.tvAmount != null) holder.tvAmount.setText("₹" + String.format(Locale.US, "%,.0f", d.getAmount()));
            if (holder.tvSanghaName != null) holder.tvSanghaName.setText("Donor: " + (d.getDonorName() != null ? d.getDonorName() : "Anonymous"));
            if (holder.tvTypeAndPurpose != null) holder.tvTypeAndPurpose.setText("Purpose: " + (d.getPurpose() != null ? d.getPurpose() : "Community Welfare"));

            SimpleDateFormat sdf = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.US);
            String dateStr = sdf.format(new Date(d.getTransactionDate() > 0 ? d.getTransactionDate() : System.currentTimeMillis()));
            if (holder.tvTxnDate != null) holder.tvTxnDate.setText("Ref: " + (d.getTransactionRef() != null ? d.getTransactionRef() : "N/A") + " • " + dateStr);
            if (holder.tvStatusBadge != null) holder.tvStatusBadge.setText("SUCCESS");
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvDonationId, tvAmount, tvSanghaName, tvTypeAndPurpose, tvTxnDate, tvStatusBadge;

            ViewHolder(View itemView) {
                super(itemView);
                tvDonationId = itemView.findViewById(R.id.tvDonationId);
                tvAmount = itemView.findViewById(R.id.tvAmount);
                tvSanghaName = itemView.findViewById(R.id.tvSanghaName);
                tvTypeAndPurpose = itemView.findViewById(R.id.tvTypeAndPurpose);
                tvTxnDate = itemView.findViewById(R.id.tvTxnDate);
                tvStatusBadge = itemView.findViewById(R.id.tvStatusBadge);
            }
        }
    }
}
