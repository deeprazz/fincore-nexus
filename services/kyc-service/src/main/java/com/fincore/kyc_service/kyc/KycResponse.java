package com.fincore.kyc_service.kyc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record KycResponse(
        UUID id,
        UUID customerId,
        String fullName,
        LocalDate dateOfBirth,
        String panNumberMasked,
        String aadhaarMasked,
        KycStatus status,
        String ocrStatus,
        BigDecimal ocrConfidence,
        String extractedPan,
        String extractedName,
        String faceMatchStatus,
        BigDecimal faceMatchConfidence,
        boolean livenessVerified,
        RiskLevel riskLevel,
        BigDecimal riskScore,
        boolean pepMatch,
        boolean sanctionsMatch,
        String riskReasons,
        String submittedBy,
        String reviewedBy,
        String reviewNotes,
        Instant createdAt,
        Instant updatedAt,
        BigDecimal processingMinutes,
        String docsSubmitted,
        List<KycDocumentResponse> documents
) {
    public static KycResponse from(KycApplication app) {
        List<KycDocumentResponse> docResponses = app.getDocuments() != null
                ? app.getDocuments().stream()
                    .map(d -> new KycDocumentResponse(
                            d.getId(),
                            d.getDocumentType(),
                            d.getFileName(),
                            d.getContentType(),
                            d.getFileSize(),
                            d.getCreatedAt()
                    ))
                    .toList()
                : List.of();

        BigDecimal durationMins = null;
        if (app.getCreatedAt() != null && app.getUpdatedAt() != null) {
            long seconds = Math.max(0, Duration.between(app.getCreatedAt(), app.getUpdatedAt()).getSeconds());
            durationMins = BigDecimal.valueOf(seconds / 60.0).setScale(1, RoundingMode.HALF_UP);
            if (app.getStatus() == KycStatus.APPROVED && durationMins.compareTo(BigDecimal.ZERO) == 0) {
                durationMins = BigDecimal.valueOf(0.1);
            }
        }

        return new KycResponse(
                app.getId(),
                app.getCustomerId(),
                app.getFullName(),
                app.getDateOfBirth(),
                app.getPanNumberMasked(),
                "XXXX-XXXX-" + app.getAadhaarLast4(),
                app.getStatus(),
                app.getOcrStatus(),
                app.getOcrConfidence(),
                app.getExtractedPan(),
                app.getExtractedName(),
                app.getFaceMatchStatus(),
                app.getFaceMatchConfidence(),
                app.isLivenessVerified(),
                app.getRiskLevel(),
                app.getRiskScore(),
                app.isPepMatch(),
                app.isSanctionsMatch(),
                app.getRiskReasons(),
                app.getSubmittedBy(),
                app.getReviewedBy(),
                app.getReviewNotes(),
                app.getCreatedAt(),
                app.getUpdatedAt(),
                durationMins,
                "Aadhaar, PAN",
                docResponses
        );
    }
}
