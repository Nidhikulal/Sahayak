package com.sahayak.app.citizen;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.sahayak.app.R;

public class RequestDetailsActivity extends AppCompatActivity {

    private String requestId;
    private AssistanceRequest request;

    private TextView tvTitleRequestId, tvStatusText, tvAssignedSanghaBadge, tvBeneficiaryName, tvCategory, tvContact, tvAddress, tvDescription, tvEvidenceDocs;
    private android.widget.LinearLayout layoutEvidenceAttachments;
    private View cardRejectionBanner;
    private TextView tvRejectionReason;
    private TextView tvStepSubmitted, tvStepAssigned, tvStepVerification, tvStepCompleted;

    private final MockRequestRepository.RequestListListener requestsListener = this::loadData;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_request_details);

        requestId = getIntent().getStringExtra("REQUEST_ID");
        if (requestId == null) requestId = "REQ-2026-0001";

        initViews();
        loadData();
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
        MockRequestRepository.refreshFromFirestore(this::loadData);
    }

    private void initViews() {
        tvTitleRequestId = findViewById(R.id.tvTitleRequestId);
        tvStatusText = findViewById(R.id.tvStatusText);
        tvAssignedSanghaBadge = findViewById(R.id.tvAssignedSanghaBadge);
        tvBeneficiaryName = findViewById(R.id.tvBeneficiaryName);
        tvCategory = findViewById(R.id.tvCategory);
        tvContact = findViewById(R.id.tvContact);
        tvAddress = findViewById(R.id.tvAddress);
        tvDescription = findViewById(R.id.tvDescription);
        tvEvidenceDocs = findViewById(R.id.tvEvidenceDocs);
        layoutEvidenceAttachments = findViewById(R.id.layoutEvidenceAttachments);

        cardRejectionBanner = findViewById(R.id.cardRejectionBanner);
        tvRejectionReason = findViewById(R.id.tvRejectionReason);

        tvStepSubmitted = findViewById(R.id.tvStepSubmitted);
        tvStepAssigned = findViewById(R.id.tvStepAssigned);
        tvStepVerification = findViewById(R.id.tvStepVerification);
        tvStepCompleted = findViewById(R.id.tvStepCompleted);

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
                    loadData();
                    Toast.makeText(RequestDetailsActivity.this, "Request details updated", Toast.LENGTH_SHORT).show();
                });
            });
        }

        View layoutSanghaOperations = findViewById(R.id.layoutSanghaOperations);
        boolean isSangha = getIntent().getBooleanExtra("IS_SANGHA", false);
        if (isSangha && layoutSanghaOperations != null) {
            View btnVerify = findViewById(R.id.btnSimulateVerify);
            if (btnVerify != null) {
                btnVerify.setOnClickListener(v -> {
                    if (request == null || (!RequestStatus.SUBMITTED.equalsIgnoreCase(request.status)
                            && !RequestStatus.ASSIGNED.equalsIgnoreCase(request.status)
                            && !RequestStatus.UNDER_VERIFICATION.equalsIgnoreCase(request.status))) {
                        Toast.makeText(this, "Only pending requests can be ground-verified.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    MockRequestRepository.updateStatus(requestId, RequestStatus.VERIFIED, null);
                    Toast.makeText(this, "Request verified on ground!", Toast.LENGTH_SHORT).show();
                    loadData();
                });
            }

            View btnComplete = findViewById(R.id.btnSimulateComplete);
            if (btnComplete != null) {
                btnComplete.setOnClickListener(v -> {
                    if (request == null || (!RequestStatus.VERIFIED.equalsIgnoreCase(request.status)
                            && !RequestStatus.IN_PROGRESS.equalsIgnoreCase(request.status))) {
                        Toast.makeText(this, "Complete ground verification before marking as completed.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    MockRequestRepository.updateStatus(requestId, RequestStatus.COMPLETED, null);
                    Toast.makeText(this, "Assistance delivered and request completed!", Toast.LENGTH_SHORT).show();
                    loadData();
                });
            }

            View btnReject = findViewById(R.id.btnSimulateReject);
            if (btnReject != null) {
                btnReject.setOnClickListener(v -> {
                    if (request == null || RequestStatus.COMPLETED.equalsIgnoreCase(request.status)
                            || RequestStatus.REJECTED.equalsIgnoreCase(request.status)) {
                        Toast.makeText(this, "Completed or already rejected requests cannot be changed.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    MockRequestRepository.updateStatus(requestId, RequestStatus.REJECTED, "Beneficiary address verification unconfirmed by Organization field visit.");
                    Toast.makeText(this, "Request rejected.", Toast.LENGTH_SHORT).show();
                    loadData();
                });
            }
        }
    }

    private void loadData() {
        request = MockRequestRepository.getById(requestId);
        if (request == null) {
            Toast.makeText(this, "Request details not found.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        if (tvTitleRequestId != null) {
            tvTitleRequestId.setText("Request " + (request.requestId != null ? request.requestId : ""));
        }
        if (tvBeneficiaryName != null) {
            String bName = request.beneficiaryName != null ? request.beneficiaryName : "Beneficiary";
            String gender = request.gender != null ? request.gender : "";
            tvBeneficiaryName.setText(bName + " (" + request.age + " yrs" + (!gender.isEmpty() ? ", " + gender : "") + ")");
        }
        if (tvCategory != null) {
            tvCategory.setText("Category: " + (request.assistanceType != null ? request.assistanceType : "General"));
        }
        if (tvContact != null) {
            tvContact.setText("Contact: " + (request.contactNumber != null && !request.contactNumber.isEmpty() ? request.contactNumber : "No phone provided"));
        }
        if (tvAddress != null) {
            tvAddress.setText("Address: " + request.getFormattedAddress());
        }
        if (tvDescription != null) {
            tvDescription.setText(request.description != null ? request.description : "No description provided.");
        }

        if (tvEvidenceDocs != null) {
            if (layoutEvidenceAttachments != null) {
                layoutEvidenceAttachments.removeAllViews();
                layoutEvidenceAttachments.setVisibility(View.GONE);
            }
            if (request.evidenceAttachments != null && !request.evidenceAttachments.isEmpty()) {
                tvEvidenceDocs.setText("Attached Documents (" + request.evidenceAttachments.size() + "):");
                if (layoutEvidenceAttachments != null) {
                    layoutEvidenceAttachments.setVisibility(View.VISIBLE);
                    for (java.util.Map<String, Object> doc : request.evidenceAttachments) {
                        if (doc == null) continue;
                        String fName = doc.get("fileName") != null ? String.valueOf(doc.get("fileName")) : "Document";
                        String mime = doc.get("mimeType") != null ? String.valueOf(doc.get("mimeType")) : "application/pdf";
                        String base64 = doc.get("base64Data") != null ? String.valueOf(doc.get("base64Data")) : "";
                        long size = doc.get("sizeBytes") instanceof Number ? ((Number) doc.get("sizeBytes")).longValue() : 0L;

                        com.google.android.material.button.MaterialButton docBtn =
                                new com.google.android.material.button.MaterialButton(
                                        this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                        docBtn.setText("View: " + fName + (size > 0 ? " (" + com.sahayak.app.sangha.DocumentAttachmentHelper.formatSize(size) + ")" : ""));
                        docBtn.setAllCaps(false);
                        docBtn.setOnClickListener(v -> viewAttachedDocument(fName, mime, base64));
                        layoutEvidenceAttachments.addView(docBtn);
                    }
                }
            } else if (request.evidenceDocuments != null && !request.evidenceDocuments.isEmpty()) {
                StringBuilder sb = new StringBuilder("Attached Documents: ");
                for (int i = 0; i < request.evidenceDocuments.size(); i++) {
                    sb.append(request.evidenceDocuments.get(i));
                    if (i < request.evidenceDocuments.size() - 1) sb.append(", ");
                }
                tvEvidenceDocs.setText(sb.toString());
            } else {
                tvEvidenceDocs.setText("Attached Documents: None provided");
            }
        }

        if (tvAssignedSanghaBadge != null) {
            if (request.assignedSanghaName != null && !request.assignedSanghaName.isEmpty()) {
                tvAssignedSanghaBadge.setText(request.assignedSanghaName);
            } else {
                tvAssignedSanghaBadge.setText("Organization Unassigned");
            }
        }

        if (tvStatusText != null) {
            tvStatusText.setText(RequestStatus.friendlyLabel(request.status));
        }

        // Rejection Check
        if (cardRejectionBanner != null && tvRejectionReason != null) {
            if (RequestStatus.REJECTED.equalsIgnoreCase(request.status) || (request.rejectionReason != null && !request.rejectionReason.isEmpty())) {
                cardRejectionBanner.setVisibility(View.VISIBLE);
                tvRejectionReason.setText("Reason: " + (request.rejectionReason != null ? request.rejectionReason : "Requirements unverified on site inspection."));
            } else {
                cardRejectionBanner.setVisibility(View.GONE);
            }
        }

        updateTimelineUI(request.status);
        updateSanghaActionButtons();
    }

    private void updateSanghaActionButtons() {
        View layoutSanghaOperations = findViewById(R.id.layoutSanghaOperations);
        if (layoutSanghaOperations == null) return;

        boolean isSangha = getIntent().getBooleanExtra("IS_SANGHA", false);
        if (!isSangha || request == null || request.status == null) {
            layoutSanghaOperations.setVisibility(View.GONE);
            return;
        }

        // Hide actions if this Sangha already rejected/forwarded the request
        String currentSanghaId = new com.sahayak.app.data.SessionManager(this).getSanghaId();
        if (currentSanghaId != null && !currentSanghaId.isEmpty()
                && request.rejectedSanghaIds != null && request.rejectedSanghaIds.contains(currentSanghaId)) {
            layoutSanghaOperations.setVisibility(View.GONE);
            return;
        }

        View btnVerify = findViewById(R.id.btnSimulateVerify);
        View btnComplete = findViewById(R.id.btnSimulateComplete);
        View btnReject = findViewById(R.id.btnSimulateReject);

        String st = request.status;
        if (RequestStatus.SUBMITTED.equalsIgnoreCase(st)
                || RequestStatus.ASSIGNED.equalsIgnoreCase(st)
                || RequestStatus.UNDER_VERIFICATION.equalsIgnoreCase(st)) {
            // Step 1: Ground Verification OR Reject
            layoutSanghaOperations.setVisibility(View.VISIBLE);
            if (btnVerify != null) btnVerify.setVisibility(View.VISIBLE);
            if (btnComplete != null) btnComplete.setVisibility(View.GONE);
            if (btnReject != null) btnReject.setVisibility(View.VISIBLE);
        } else if (RequestStatus.VERIFIED.equalsIgnoreCase(st)
                || RequestStatus.IN_PROGRESS.equalsIgnoreCase(st)) {
            // Step 2: Completed OR Reject
            layoutSanghaOperations.setVisibility(View.VISIBLE);
            if (btnVerify != null) btnVerify.setVisibility(View.GONE);
            if (btnComplete != null) btnComplete.setVisibility(View.VISIBLE);
            if (btnReject != null) btnReject.setVisibility(View.VISIBLE);
        } else {
            // Terminal states: COMPLETED, REJECTED, No Sangha Available
            layoutSanghaOperations.setVisibility(View.GONE);
        }
    }

    private void updateTimelineUI(String status) {
        if (tvStepSubmitted != null) tvStepSubmitted.setText("✓ 1. Request Submitted");
        if (tvStepAssigned != null) tvStepAssigned.setText("✓ 2. Forwarded & Assigned to Organization");

        if (RequestStatus.SUBMITTED.equals(status)) {
            if (tvStepAssigned != null) tvStepAssigned.setText("⏳ 2. Awaiting Organization Assignment");
            if (tvStepVerification != null) tvStepVerification.setText("○ 3. On-Ground Verification");
            if (tvStepCompleted != null) tvStepCompleted.setText("○ 4. Relief Aid Delivery & Completion");
        } else if (RequestStatus.ASSIGNED.equals(status) || RequestStatus.UNDER_VERIFICATION.equals(status)) {
            if (tvStepVerification != null) tvStepVerification.setText("⏳ 3. On-Ground Verification in Progress");
            if (tvStepCompleted != null) tvStepCompleted.setText("○ 4. Relief Aid Delivery & Completion");
        } else if (RequestStatus.VERIFIED.equals(status) || RequestStatus.IN_PROGRESS.equals(status)) {
            if (tvStepVerification != null) tvStepVerification.setText("✓ 3. On-Ground Request Verified");
            if (tvStepCompleted != null) tvStepCompleted.setText("⏳ 4. Relief Aid Delivery in Progress");
        } else if (RequestStatus.COMPLETED.equals(status)) {
            if (tvStepVerification != null) tvStepVerification.setText("✓ 3. On-Ground Request Verified");
            if (tvStepCompleted != null) tvStepCompleted.setText("✓ 4. Relief Aid Delivered & Completed");
        } else if (RequestStatus.REJECTED.equals(status)) {
            if (tvStepVerification != null) tvStepVerification.setText("❌ 3. Request Rejected on Verification");
            if (tvStepCompleted != null) tvStepCompleted.setText("○ 4. Closed");
        }
    }

    private void viewAttachedDocument(String fileName, String mimeType, String base64Data) {
        if (base64Data == null || base64Data.isEmpty()) {
            Toast.makeText(this, "Document content unavailable.", Toast.LENGTH_SHORT).show();
            return;
        }
        if (mimeType != null && mimeType.startsWith("image/")) {
            android.graphics.Bitmap bmp = com.sahayak.app.sangha.DocumentAttachmentHelper.decodeImage(base64Data);
            if (bmp == null) {
                Toast.makeText(this, "Could not decode image.", Toast.LENGTH_SHORT).show();
                return;
            }
            android.widget.ImageView iv = new android.widget.ImageView(this);
            iv.setAdjustViewBounds(true);
            iv.setImageBitmap(bmp);
            iv.setPadding(24, 24, 24, 24);
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(fileName)
                    .setView(iv)
                    .setPositiveButton("Close", null)
                    .show();
        } else {
            try {
                java.io.File out = com.sahayak.app.sangha.DocumentAttachmentHelper.writeTempFile(this, fileName, base64Data);
                android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(
                        this, getPackageName() + ".fileprovider", out);
                android.content.Intent viewIntent = new android.content.Intent(android.content.Intent.ACTION_VIEW);
                viewIntent.setDataAndType(uri, mimeType != null && !mimeType.isEmpty() ? mimeType : "application/pdf");
                viewIntent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(android.content.Intent.createChooser(viewIntent, "Open Document"));
            } catch (Exception e) {
                Toast.makeText(this, "No viewer app found for " + fileName, Toast.LENGTH_LONG).show();
            }
        }
    }
}
