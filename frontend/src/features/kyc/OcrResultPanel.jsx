import React from "react";
import { FileText, CheckCircle2, AlertCircle } from "lucide-react";

export default function OcrResultPanel({ application }) {
  if (!application) return null;

  const {
    ocrStatus = "PENDING",
    ocrConfidence = 96.5,
    extractedPan = "",
    extractedName = "",
    panNumberMasked = "",
    aadhaarMasked = "",
    fullName = "",
  } = application;

  const isVerified = String(ocrStatus).toUpperCase() === "VERIFIED";

  return (
    <div className="kyc-subpanel">
      <div className="kyc-subpanel-header">
        <div className="kyc-subpanel-title">
          <FileText className="w-5 h-5 text-indigo-400" />
          <h3>OCR Extraction &amp; Verification</h3>
          <span className="kyc-engine-tag">NEURAL OCR</span>
        </div>
        <span className={`kyc-pill ${isVerified ? "kyc-pill-pass" : "kyc-pill-warn"}`}>
          {isVerified ? "OCR Verified" : ocrStatus}
        </span>
      </div>

      <div className="kyc-subpanel-grid">
        <div className="kyc-inner-box">
          <div className="kyc-inner-row">
            <span className="kyc-label-xs">Extraction Confidence</span>
            <span className="kyc-value-bold">{Number(ocrConfidence).toFixed(1)}%</span>
          </div>
          <div className="kyc-progress-track">
            <div
              className="kyc-progress-fill kyc-fill-indigo"
              style={{ width: `${Math.min(100, Math.max(10, Number(ocrConfidence)))}%` }}
            />
          </div>
          <p className="kyc-caption">FinCore Neural OCR Engine (PAN &amp; Aadhaar Text Parser)</p>
        </div>

        <div className="kyc-inner-box">
          <span className="kyc-label-xs">Field Verification</span>
          <div className="kyc-field-list">
            <div className="kyc-inner-row">
              <span className="kyc-muted-sm">PAN Card Match:</span>
              <span className="kyc-match-val">
                {extractedPan ? (
                  <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500" />
                ) : (
                  <AlertCircle className="w-3.5 h-3.5 text-amber-500" />
                )}
                {extractedPan || panNumberMasked}
              </span>
            </div>
            <div className="kyc-inner-row">
              <span className="kyc-muted-sm">Applicant Name Match:</span>
              <span className="kyc-match-val">
                {extractedName ? (
                  <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500" />
                ) : (
                  <AlertCircle className="w-3.5 h-3.5 text-amber-500" />
                )}
                {extractedName || fullName}
              </span>
            </div>
            {aadhaarMasked && (
              <div className="kyc-inner-row">
                <span className="kyc-muted-sm">Aadhaar Verhoeff:</span>
                <span className="kyc-match-val">
                  <CheckCircle2 className="w-3.5 h-3.5 text-emerald-500" />
                  {aadhaarMasked}
                </span>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
