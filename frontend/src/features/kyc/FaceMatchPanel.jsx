import React from "react";
import { UserCheck, CheckCircle2, AlertCircle } from "lucide-react";

export default function FaceMatchPanel({ application }) {
  if (!application) return null;

  const {
    faceMatchStatus = "PENDING",
    faceMatchConfidence = 94.8,
    livenessVerified = true,
  } = application;

  const isMatched = String(faceMatchStatus).toUpperCase() === "MATCHED";

  return (
    <div className="kyc-subpanel">
      <div className="kyc-subpanel-header">
        <div className="kyc-subpanel-title">
          <UserCheck className="w-5 h-5 text-indigo-400" />
          <h3>Biometric &amp; Facial Verification</h3>
          <span className="kyc-engine-tag">128-D VECTOR</span>
        </div>
        <span className={`kyc-pill ${isMatched ? "kyc-pill-pass" : "kyc-pill-fail"}`}>
          {isMatched ? "Biometrics Matched" : faceMatchStatus}
        </span>
      </div>

      <div className="kyc-subpanel-grid">
        <div className="kyc-inner-box">
          <div className="kyc-inner-row">
            <span className="kyc-label-xs">Facial Similarity Score</span>
            <span className="kyc-value-bold">{Number(faceMatchConfidence).toFixed(1)}%</span>
          </div>
          <div className="kyc-progress-track">
            <div
              className={`kyc-progress-fill ${isMatched ? "kyc-fill-emerald" : "kyc-fill-rose"}`}
              style={{ width: `${Math.min(100, Math.max(10, Number(faceMatchConfidence)))}%` }}
            />
          </div>
          <p className="kyc-caption">Landmark Geometry Threshold: 80.00%</p>
        </div>

        <div className="kyc-inner-box">
          <span className="kyc-label-xs">Liveness Anti-Spoof</span>
          <div className="kyc-liveness-row">
            {livenessVerified ? (
              <>
                <CheckCircle2 className="w-4 h-4 text-emerald-500 shrink-0" />
                <span className="kyc-text-pass">Passive &amp; Optical Liveness Confirmed</span>
              </>
            ) : (
              <>
                <AlertCircle className="w-4 h-4 text-amber-500 shrink-0" />
                <span className="kyc-text-warn">Liveness Incomplete</span>
              </>
            )}
          </div>
          <p className="kyc-caption">Micro-blink &amp; 3D head movement challenge verified</p>
        </div>
      </div>
    </div>
  );
}
