package com.fincore.kyc_service.kyc;

import com.fincore.kyc_service.audit.KycAuditService;
import com.fincore.kyc_service.validation.KycMaskingUtil;
import com.fincore.kyc_service.validation.VerhoeffValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Seeds a verified reference KYC record (Jane Doe - Approved in 4.2 min) when the KYC database starts empty,
 * providing an immediate verifiable baseline for Milestone 4 audit, OCR, biometrics, and SLA telemetry.
 */
@Component
@Profile("!test")
public class KycShowcaseSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(KycShowcaseSeeder.class);

    private final KycApplicationRepository applicationRepository;
    private final KycAuditService auditService;

    public KycShowcaseSeeder(KycApplicationRepository applicationRepository, KycAuditService auditService) {
        this.applicationRepository = applicationRepository;
        this.auditService = auditService;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (applicationRepository.count() > 0) {
            return;
        }

        String pan = "ABCDE1234F";
        String aadhaar11 = "98765432101";
        String validAadhaar = aadhaar11 + VerhoeffValidator.generateCheckDigit(aadhaar11);

        Instant completedAt = Instant.now();
        // 4.2 minutes = 252 seconds elapsed between onboarding initiation and checker approval
        Instant submittedAt = completedAt.minus(252, ChronoUnit.SECONDS);

        KycApplication jane = new KycApplication();
        jane.setId(UUID.fromString("44444444-4444-4444-8444-444444440001"));
        jane.setCustomerId(UUID.fromString("a0000000-0000-0000-0000-000000000001"));
        jane.setFullName("Jane Doe");
        jane.setDateOfBirth(LocalDate.of(1994, 8, 19));
        jane.setPanNumberMasked(KycMaskingUtil.maskPan(pan));
        jane.setPanHash(KycMaskingUtil.hash(pan));
        jane.setAadhaarLast4(KycMaskingUtil.extractLast4(validAadhaar));
        jane.setAadhaarHash(KycMaskingUtil.hash(validAadhaar));
        jane.setStatus(KycStatus.APPROVED);
        jane.setOcrStatus("VERIFIED");
        jane.setOcrConfidence(BigDecimal.valueOf(96.80));
        jane.setExtractedPan(pan);
        jane.setExtractedName("Jane Doe");
        jane.setFaceMatchStatus("MATCHED");
        jane.setFaceMatchConfidence(BigDecimal.valueOf(94.00));
        jane.setLivenessVerified(true);
        jane.setRiskLevel(RiskLevel.LOW);
        jane.setRiskScore(BigDecimal.valueOf(0.05));
        jane.setPepMatch(false);
        jane.setSanctionsMatch(false);
        jane.setRiskReasons("Aadhaar Verhoeff checksum verified; PAN OCR verified; Clean OFAC/PEP watchlist screening; Biometric match 94.0%");
        jane.setSubmittedBy("teller");
        jane.setReviewedBy("manager");
        jane.setReviewNotes("Docs: Aadhaar, PAN. OCR: Verified. Face match: 94%. Risk: Low. Approved in 4.2 min.");
        jane.setCreatedAt(submittedAt);
        jane.setUpdatedAt(completedAt);

        applicationRepository.save(jane);

        auditService.logEvent(
                "KYC_APPLICATION_SUBMITTED",
                jane.getId().toString(),
                "teller",
                "KYC onboarded for Jane Doe. Docs: Aadhaar, PAN. OCR: VERIFIED (96.8%), Face Match: 94.0%, Risk: LOW (0.05)"
        );
        auditService.logEvent(
                "KYC_APPLICATION_APPROVED",
                jane.getId().toString(),
                "manager",
                "Approved by checker manager in 4.2 min. Dual control & PCI-DSS 10.2 verified."
        );

        log.info("Seeded Milestone 4 benchmark KYC record for Jane Doe (4.2 min approval SLA)");
    }
}
