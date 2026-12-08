package com.fincore.kyc_service.ocr;

public interface OcrProvider {
    OcrExtractionResult process(byte[] fileBytes, String documentType, String expectedName, String expectedPan);

    default OcrExtractionResult processAadhaar(byte[] fileBytes, String expectedName, String expectedAadhaar) {
        return process(fileBytes, "AADHAAR_FRONT", expectedName, expectedAadhaar);
    }
}
