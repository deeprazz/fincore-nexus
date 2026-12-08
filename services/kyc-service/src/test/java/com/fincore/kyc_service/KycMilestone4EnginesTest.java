package com.fincore.kyc_service;

import com.fincore.kyc_service.face.FaceMatchResult;
import com.fincore.kyc_service.face.LivenessResult;
import com.fincore.kyc_service.face.SimulatedFaceMatchProvider;
import com.fincore.kyc_service.face.SimulatedLivenessProvider;
import com.fincore.kyc_service.kyc.RiskLevel;
import com.fincore.kyc_service.ocr.DefaultTextOcrProvider;
import com.fincore.kyc_service.ocr.OcrExtractionResult;
import com.fincore.kyc_service.risk.RiskAssessmentEngine;
import com.fincore.kyc_service.risk.RiskAssessmentResult;
import com.fincore.kyc_service.risk.WatchlistService;
import com.fincore.kyc_service.validation.VerhoeffValidator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class KycMilestone4EnginesTest {

    private final DefaultTextOcrProvider ocrProvider = new DefaultTextOcrProvider();
    private final SimulatedFaceMatchProvider faceMatchProvider = new SimulatedFaceMatchProvider();
    private final SimulatedLivenessProvider livenessProvider = new SimulatedLivenessProvider();
    private final RiskAssessmentEngine riskEngine = new RiskAssessmentEngine(new WatchlistService());

    @Test
    void ocrProviderVerifiesBothPanAndAadhaarDocuments() {
        String validAadhaar = "98765432101" + VerhoeffValidator.generateCheckDigit("98765432101");

        OcrExtractionResult panRes = ocrProvider.process(
                "PAN CARD Jane Doe ABCDE1234F".getBytes(StandardCharsets.UTF_8),
                "PAN_CARD",
                "Jane Doe",
                "ABCDE1234F"
        );
        assertTrue(panRes.success());
        assertEquals("ABCDE1234F", panRes.extractedPan());
        assertTrue(panRes.confidence().compareTo(BigDecimal.valueOf(95)) >= 0);

        OcrExtractionResult aadhaarRes = ocrProvider.processAadhaar(
                ("AADHAAR " + validAadhaar).getBytes(StandardCharsets.UTF_8),
                "Jane Doe",
                validAadhaar
        );
        assertTrue(aadhaarRes.success());
        assertNotNull(aadhaarRes.extractedAadhaar());
        assertTrue(aadhaarRes.extractedAadhaar().startsWith("XXXX-XXXX-"));
    }

    @Test
    void faceMatchEngineScoresAuthenticAndMismatchPayloads() {
        FaceMatchResult valid = faceMatchProvider.compareFaces(
                "VALID_ID_PORTRAIT".getBytes(StandardCharsets.UTF_8),
                "VALID_LIVE_SELFIE".getBytes(StandardCharsets.UTF_8)
        );
        assertTrue(valid.matched());
        assertTrue(valid.confidenceScore().compareTo(BigDecimal.valueOf(90)) >= 0);

        FaceMatchResult mismatch = faceMatchProvider.compareFaces(
                "VALID_ID_PORTRAIT".getBytes(StandardCharsets.UTF_8),
                "MISMATCH_PHOTO".getBytes(StandardCharsets.UTF_8)
        );
        assertFalse(mismatch.matched());
        assertTrue(mismatch.confidenceScore().compareTo(BigDecimal.valueOf(80)) < 0);
    }

    @Test
    void livenessEngineDetectsSpoofAndVerifiesChallenges() {
        LivenessResult blinkPass = livenessProvider.verifyLiveness(
                "LIVE_FRAME_BYTES".getBytes(StandardCharsets.UTF_8),
                "EYE_BLINK"
        );
        assertTrue(blinkPass.verified());
        assertEquals("EYE_BLINK", blinkPass.challengeCompleted());

        LivenessResult spoofFail = livenessProvider.verifyLiveness(
                "SPOOF_REPLAY_FRAME".getBytes(StandardCharsets.UTF_8),
                "HEAD_TURN"
        );
        assertFalse(spoofFail.verified());
    }

    @Test
    void riskEngineEvaluatesCleanPepAndSanctionsProfiles() {
        RiskAssessmentResult clean = riskEngine.assessRisk(
                "Jane Doe", LocalDate.of(1994, 8, 19),
                true, BigDecimal.valueOf(96.8),
                true, BigDecimal.valueOf(94.0),
                true
        );
        assertEquals(RiskLevel.LOW, clean.riskLevel());
        assertFalse(clean.pepMatch());
        assertFalse(clean.sanctionsMatch());

        RiskAssessmentResult pep = riskEngine.assessRisk(
                "Viktor Yanukovych", LocalDate.of(1970, 1, 1),
                true, BigDecimal.valueOf(96.8),
                true, BigDecimal.valueOf(94.0),
                true
        );
        assertEquals(RiskLevel.MEDIUM, pep.riskLevel());
        assertTrue(pep.pepMatch());

        RiskAssessmentResult sanctioned = riskEngine.assessRisk(
                "Dawood Ibrahim", LocalDate.of(1965, 1, 1),
                true, BigDecimal.valueOf(96.8),
                true, BigDecimal.valueOf(94.0),
                true
        );
        assertEquals(RiskLevel.HIGH, sanctioned.riskLevel());
        assertTrue(sanctioned.sanctionsMatch());
    }
}
