import React, { useState, useEffect, useCallback } from "react";
import {
  FileSearch,
  ScanFace,
  Eye,
  ShieldAlert,
  ShieldCheck,
  KeyRound,
  Play,
  CheckCircle2,
  XCircle,
  Loader2,
  RefreshCw,
  AlertCircle,
} from "lucide-react";
import {
  validateKycOcr,
  validateKycFaceMatch,
  validateKycLiveness,
  validateKycRisk,
  getKycAuditLogs,
  getPciDssReport,
  verifyAuditIntegrity,
} from "../../api/kyc";
import { useAuth } from "../../context/AuthContext";
import DocumentUpload from "./DocumentUpload";
import WebcamCapture from "./WebcamCapture";
import { RiskBadge } from "./RiskPanel";
import ComplianceChecklist from "../compliance/ComplianceChecklist";
import AuditIntegrityPanel from "../compliance/AuditIntegrityPanel";
import { playValidationTick, playSuccessChime } from "../../utils/soundEffects";

const VALIDATION_SCREENS = [
  { id: "ocr", label: "1. Document OCR", icon: FileSearch },
  { id: "face", label: "2. Face Match Accuracy", icon: ScanFace },
  { id: "liveness", label: "3. Liveness Detection", icon: Eye },
  { id: "risk", label: "4. Risk Scoring", icon: ShieldAlert },
  { id: "compliance", label: "5. Compliance Check", icon: ShieldCheck },
  { id: "audit", label: "6. Audit Integrity", icon: KeyRound },
];

export default function KycValidationWorkbench() {
  const { auth } = useAuth();
  const [activeScreen, setActiveScreen] = useState("ocr");
  const [suiteRunning, setSuiteRunning] = useState(false);
  const [suiteStatus, setSuiteStatus] = useState({});
  const [validationError, setValidationError] = useState(null);

  // 1. OCR state
  const [ocrForm, setOcrForm] = useState({
    fullName: "Jane Doe",
    panNumber: "ABCDE1234F",
    aadhaarNumber: "987654321012",
  });
  const [ocrPanFile, setOcrPanFile] = useState(null);
  const [ocrAadhaarFile, setOcrAadhaarFile] = useState(null);
  const [ocrResult, setOcrResult] = useState(null);
  const [ocrLoading, setOcrLoading] = useState(false);

  // 2. Face Match state
  const [faceApplicant, setFaceApplicant] = useState("Jane Doe");
  const [idPhotoFile, setIdPhotoFile] = useState(null);
  const [selfieMatchFile, setSelfieMatchFile] = useState(null);
  const [faceResult, setFaceResult] = useState(null);
  const [faceLoading, setFaceLoading] = useState(false);

  // 3. Liveness state
  const [livenessChallenge, setLivenessChallenge] = useState("EYE_BLINK");
  const [livenessFile, setLivenessFile] = useState(null);
  const [livenessResult, setLivenessResult] = useState(null);
  const [livenessLoading, setLivenessLoading] = useState(false);

  // 4. Risk Scoring state
  const [riskInput, setRiskInput] = useState({
    fullName: "Jane Doe",
    dateOfBirth: "1994-08-19",
    ocrVerified: true,
    ocrConfidence: 96.8,
    faceMatched: true,
    faceMatchConfidence: 94.0,
    livenessVerified: true,
  });
  const [riskResult, setRiskResult] = useState(null);
  const [riskLoading, setRiskLoading] = useState(false);

  // 6. Audit feed state
  const [kycAuditData, setKycAuditData] = useState(null);
  const [auditLoading, setAuditLoading] = useState(false);

  const loadKycAudit = useCallback(async () => {
    try {
      setAuditLoading(true);
      const data = await getKycAuditLogs(auth);
      setKycAuditData(data);
    } catch {
      // ignore if offline
    } finally {
      setAuditLoading(false);
    }
  }, [auth]);

  useEffect(() => {
    if (activeScreen === "audit") {
      loadKycAudit();
    }
  }, [activeScreen, loadKycAudit]);

  const runOcrValidation = async () => {
    setOcrLoading(true);
    setValidationError(null);
    try {
      const fd = new FormData();
      fd.append("fullName", ocrForm.fullName);
      fd.append("panNumber", ocrForm.panNumber);
      fd.append("aadhaarNumber", ocrForm.aadhaarNumber);
      if (ocrPanFile) fd.append("panFile", ocrPanFile);
      if (ocrAadhaarFile) fd.append("aadhaarFile", ocrAadhaarFile);
      const res = await validateKycOcr(fd, auth);
      setOcrResult(res);
      setSuiteStatus((prev) => ({ ...prev, ocr: res.passed ? "PASS" : "FAIL" }));
      playValidationTick(1);
      return res;
    } catch (err) {
      const msg = err?.message || "Document OCR validation failed";
      setValidationError(`Document OCR Error: ${msg}`);
      setOcrResult({ passed: false, ocrStatus: "ERROR", notes: msg });
      setSuiteStatus((prev) => ({ ...prev, ocr: "FAIL" }));
    } finally {
      setOcrLoading(false);
    }
  };

  const runFaceValidation = async () => {
    setFaceLoading(true);
    setValidationError(null);
    try {
      const fd = new FormData();
      fd.append("applicantName", faceApplicant);
      if (idPhotoFile) fd.append("idPhoto", idPhotoFile);
      if (selfieMatchFile) fd.append("selfiePhoto", selfieMatchFile);
      const res = await validateKycFaceMatch(fd, auth);
      setFaceResult(res);
      setSuiteStatus((prev) => ({ ...prev, face: res.matched ? "PASS" : "FAIL" }));
      playValidationTick(2);
      return res;
    } catch (err) {
      const msg = err?.message || "Face match validation failed";
      setValidationError(`Face Match Error: ${msg}`);
      setFaceResult({ matched: false, confidenceScore: 0, details: msg });
      setSuiteStatus((prev) => ({ ...prev, face: "FAIL" }));
    } finally {
      setFaceLoading(false);
    }
  };

  const runLivenessValidation = async () => {
    setLivenessLoading(true);
    setValidationError(null);
    try {
      const fd = new FormData();
      fd.append("challengeType", livenessChallenge);
      if (livenessFile) fd.append("selfieFile", livenessFile);
      const res = await validateKycLiveness(fd, auth);
      setLivenessResult(res);
      setSuiteStatus((prev) => ({ ...prev, liveness: res.verified ? "PASS" : "FAIL" }));
      playValidationTick(3);
      return res;
    } catch (err) {
      const msg = err?.message || "Liveness validation failed";
      setValidationError(`Liveness Detection Error: ${msg}`);
      setLivenessResult({ verified: false, antiSpoofScore: 0, details: msg });
      setSuiteStatus((prev) => ({ ...prev, liveness: "FAIL" }));
    } finally {
      setLivenessLoading(false);
    }
  };

  const runRiskValidation = async (overrideInput = null) => {
    setRiskLoading(true);
    setValidationError(null);
    try {
      const payload = overrideInput || riskInput;
      const res = await validateKycRisk(payload, auth);
      setRiskResult(res);
      setSuiteStatus((prev) => ({ ...prev, risk: res.riskLevel ? "PASS" : "FAIL" }));
      playValidationTick(4);
      return res;
    } catch (err) {
      const msg = err?.message || "Risk scoring failed";
      setValidationError(`Risk Scoring Error: ${msg}`);
      setRiskResult({ riskLevel: "HIGH", riskScore: 1.0, reasons: [msg] });
      setSuiteStatus((prev) => ({ ...prev, risk: "FAIL" }));
    } finally {
      setRiskLoading(false);
    }
  };

  const runAllValidations = async () => {
    setSuiteRunning(true);
    setValidationError(null);
    try {
      await runOcrValidation();
      await runFaceValidation();
      await runLivenessValidation();
      await runRiskValidation();

      try {
        const pciReport = await getPciDssReport(auth);
        const pciOk = Number(pciReport?.overallCompliancePercent ?? 100) >= 90;
        setSuiteStatus((prev) => ({ ...prev, compliance: pciOk ? "PASS" : "FAIL" }));
        playValidationTick(5);
      } catch (err) {
        setSuiteStatus((prev) => ({ ...prev, compliance: "FAIL" }));
        setValidationError((prev) => prev || `Compliance Check Error: ${err.message}`);
      }

      try {
        const integrity = await verifyAuditIntegrity(auth);
        const auditOk = integrity?.overallValid !== false;
        setSuiteStatus((prev) => ({ ...prev, audit: auditOk ? "PASS" : "FAIL" }));
      } catch (err) {
        setSuiteStatus((prev) => ({ ...prev, audit: "FAIL" }));
        setValidationError((prev) => prev || `Audit Integrity Error: ${err.message}`);
      }

      await loadKycAudit();
      playSuccessChime();
    } finally {
      setSuiteRunning(false);
    }
  };

  return (
    <div className="space-y-5">
      {/* Header + Run All Bar */}
      <div className="kyc-filter-bar">
        <div>
          <h3 className="kyc-modal-title" style={{ fontSize: "16px" }}>
            Milestone 4 Validation Framework
          </h3>
          <p className="kyc-caption">
            Interactive live diagnostic verification across all 6 KYC &amp; Compliance gates
          </p>
        </div>
        <button
          type="button"
          onClick={runAllValidations}
          disabled={suiteRunning}
          className="primary-button"
          style={{ minHeight: "36px", padding: "8px 16px", fontSize: "12px" }}
        >
          {suiteRunning ? (
            <>
              <Loader2 className="w-4 h-4 animate-spin" /> Running 6-Gate Suite...
            </>
          ) : (
            <>
              <Play className="w-4 h-4" /> Execute All 6 Validations
            </>
          )}
        </button>
      </div>

      {/* 6 Validation Screen Tabs */}
      {validationError && (
        <div className="kyc-alert-error">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{validationError}</span>
        </div>
      )}

      <div className="kyc-validation-tabs">
        {VALIDATION_SCREENS.map(({ id, label, icon: Icon }) => {
          const isActive = activeScreen === id;
          const gateState = suiteStatus[id];
          return (
            <button
              key={id}
              type="button"
              onClick={() => setActiveScreen(id)}
              className={`kyc-filter-tab-btn ${isActive ? "active" : ""}`}
            >
              <Icon size={14} />
              <span>{label}</span>
              {gateState === "PASS" && <CheckCircle2 size={13} className="text-emerald-400" />}
              {gateState === "FAIL" && <XCircle size={13} className="text-rose-400" />}
            </button>
          );
        })}
      </div>

      {/* Screen 1: Document OCR */}
      {activeScreen === "ocr" && (
        <div className="kyc-subpanel space-y-4">
          <div className="kyc-subpanel-header">
            <div className="kyc-subpanel-title">
              <FileSearch className="w-5 h-5 text-indigo-400" />
              <h3>Validation Screen 1 · Document OCR &amp; Verhoeff Checksum</h3>
            </div>
            <button type="button" onClick={runOcrValidation} disabled={ocrLoading} className="primary-button" style={{ fontSize: "12px", padding: "7px 14px" }}>
              {ocrLoading ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}
              Run OCR Check
            </button>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
            <div>
              <label className="kyc-field-label">Applicant Full Name</label>
              <input
                type="text"
                value={ocrForm.fullName}
                onChange={(e) => setOcrForm((p) => ({ ...p, fullName: e.target.value }))}
                className="kyc-input"
              />
            </div>
            <div>
              <label className="kyc-field-label">PAN Number</label>
              <input
                type="text"
                maxLength={10}
                value={ocrForm.panNumber}
                onChange={(e) => setOcrForm((p) => ({ ...p, panNumber: e.target.value.toUpperCase() }))}
                className="kyc-input font-mono uppercase"
              />
            </div>
            <div>
              <label className="kyc-field-label">Aadhaar Number (12 digits)</label>
              <input
                type="text"
                maxLength={14}
                value={ocrForm.aadhaarNumber}
                onChange={(e) => setOcrForm((p) => ({ ...p, aadhaarNumber: e.target.value }))}
                className="kyc-input font-mono"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <DocumentUpload label="Upload PAN Document (Optional)" file={ocrPanFile} onChange={setOcrPanFile} />
            <DocumentUpload label="Upload Aadhaar Document (Optional)" file={ocrAadhaarFile} onChange={setOcrAadhaarFile} />
          </div>

          {ocrResult && (
            <div className="kyc-inner-box space-y-3">
              <div className="kyc-inner-row">
                <span className="kyc-value-bold">OCR Verification Verdict</span>
                <span className={`kyc-pill ${ocrResult.passed ? "kyc-pill-pass" : "kyc-pill-fail"}`}>
                  {ocrResult.ocrStatus || (ocrResult.passed ? "VERIFIED" : "FAILED")} ({Number(ocrResult.combinedConfidence || 0).toFixed(1)}%)
                </span>
              </div>
              <div className="grid grid-cols-2 md:grid-cols-4 gap-3 text-xs">
                <div>
                  <span className="kyc-label-xs">PAN Regex Valid</span>
                  <p className="kyc-value-bold">{ocrResult.panValidFormat ? "PASS" : "FAIL"} ({ocrResult.panMasked})</p>
                </div>
                <div>
                  <span className="kyc-label-xs">Aadhaar Verhoeff</span>
                  <p className="kyc-value-bold">{ocrResult.aadhaarValidVerhoeff ? "PASS" : "FAIL"} ({ocrResult.aadhaarMasked})</p>
                </div>
                <div>
                  <span className="kyc-label-xs">PAN OCR Confidence</span>
                  <p className="kyc-value-bold">{ocrResult.panConfidence}%</p>
                </div>
                <div>
                  <span className="kyc-label-xs">Aadhaar OCR Confidence</span>
                  <p className="kyc-value-bold">{ocrResult.aadhaarConfidence}%</p>
                </div>
              </div>
              <p className="kyc-caption">{ocrResult.notes}</p>
            </div>
          )}
        </div>
      )}

      {/* Screen 2: Face Match Accuracy */}
      {activeScreen === "face" && (
        <div className="kyc-subpanel space-y-4">
          <div className="kyc-subpanel-header">
            <div className="kyc-subpanel-title">
              <ScanFace className="w-5 h-5 text-indigo-400" />
              <h3>Validation Screen 2 · Facial Biometric Accuracy</h3>
            </div>
            <button type="button" onClick={runFaceValidation} disabled={faceLoading} className="primary-button" style={{ fontSize: "12px", padding: "7px 14px" }}>
              {faceLoading ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}
              Run Face Match
            </button>
          </div>

          <div>
            <label className="kyc-field-label">Applicant Identifier</label>
            <input type="text" value={faceApplicant} onChange={(e) => setFaceApplicant(e.target.value)} className="kyc-input" />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <DocumentUpload label="Government ID Portrait Photo (Optional)" file={idPhotoFile} onChange={setIdPhotoFile} accept="image/*" />
            <DocumentUpload label="Applicant Live Selfie Photo (Optional)" file={selfieMatchFile} onChange={setSelfieMatchFile} accept="image/*" />
          </div>

          {faceResult && (
            <div className="kyc-inner-box space-y-3">
              <div className="kyc-inner-row">
                <span className="kyc-value-bold">Biometric Similarity Result</span>
                <span className={`kyc-pill ${faceResult.matched ? "kyc-pill-pass" : "kyc-pill-fail"}`}>
                  {faceResult.matched ? "MATCHED" : "MISMATCH"} · {Number(faceResult.confidenceScore || 0).toFixed(2)}%
                </span>
              </div>
              <div className="kyc-progress-track">
                <div
                  className={`kyc-progress-fill ${faceResult.matched ? "kyc-fill-emerald" : "kyc-fill-rose"}`}
                  style={{ width: `${Math.min(100, Number(faceResult.confidenceScore || 0))}%` }}
                />
              </div>
              <p className="kyc-caption">
                Engine: {faceResult.provider} · Threshold: {faceResult.threshold}% · {faceResult.details}
              </p>
            </div>
          )}
        </div>
      )}

      {/* Screen 3: Liveness Detection */}
      {activeScreen === "liveness" && (
        <div className="kyc-subpanel space-y-4">
          <div className="kyc-subpanel-header">
            <div className="kyc-subpanel-title">
              <Eye className="w-5 h-5 text-indigo-400" />
              <h3>Validation Screen 3 · Passive &amp; Optical Liveness Anti-Spoof</h3>
            </div>
            <button type="button" onClick={runLivenessValidation} disabled={livenessLoading} className="primary-button" style={{ fontSize: "12px", padding: "7px 14px" }}>
              {livenessLoading ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}
              Verify Liveness
            </button>
          </div>

          <div>
            <label className="kyc-field-label">Anti-Spoof Protocol</label>
            <select value={livenessChallenge} onChange={(e) => setLivenessChallenge(e.target.value)} className="kyc-input">
              <option value="EYE_BLINK">EYE_BLINK — Corneal Blink &amp; Optical Micro-Movement</option>
              <option value="HEAD_TURN">HEAD_TURN — 3D Yaw Angular Landmark Trajectory</option>
              <option value="SMILE_CHALLENGE">SMILE_CHALLENGE — Active Facial Muscle Micro-Dynamics</option>
            </select>
          </div>

          <WebcamCapture challenge={livenessChallenge} onCapture={setLivenessFile} />

          {livenessResult && (
            <div className="kyc-inner-box space-y-2">
              <div className="kyc-inner-row">
                <span className="kyc-value-bold">Challenge Protocol: {livenessResult.challengeCompleted}</span>
                <span className={`kyc-pill ${livenessResult.verified ? "kyc-pill-pass" : "kyc-pill-fail"}`}>
                  {livenessResult.verified ? "LIVENESS CONFIRMED" : "SPOOF DETECTED"} ({livenessResult.antiSpoofScore}%)
                </span>
              </div>
              <p className="kyc-caption">{livenessResult.details}</p>
            </div>
          )}
        </div>
      )}

      {/* Screen 4: Risk Scoring */}
      {activeScreen === "risk" && (
        <div className="kyc-subpanel space-y-4">
          <div className="kyc-subpanel-header">
            <div className="kyc-subpanel-title">
              <ShieldAlert className="w-5 h-5 text-indigo-400" />
              <h3>Validation Screen 4 · Risk Scoring, PEP &amp; Sanctions Watchlist</h3>
            </div>
            <button type="button" onClick={() => runRiskValidation()} disabled={riskLoading} className="primary-button" style={{ fontSize: "12px", padding: "7px 14px" }}>
              {riskLoading ? <Loader2 className="w-3.5 h-3.5 animate-spin" /> : <Play className="w-3.5 h-3.5" />}
              Compute Risk Score
            </button>
          </div>

          {/* Preset Test Profiles */}
          <div className="flex flex-wrap gap-2">
            {[
              { label: "Clean Profile (Jane Doe)", name: "Jane Doe", dob: "1994-08-19" },
              { label: "PEP Registry Match (Viktor Yanukovych)", name: "Viktor Yanukovych", dob: "1970-07-09" },
              { label: "OFAC Sanction Match (Dawood Ibrahim)", name: "Dawood Ibrahim", dob: "1955-12-26" },
            ].map((preset) => (
              <button
                key={preset.name}
                type="button"
                className="secondary-button"
                style={{ fontSize: "11px", padding: "5px 10px" }}
                onClick={() => {
                  const next = { ...riskInput, fullName: preset.name, dateOfBirth: preset.dob };
                  setRiskInput(next);
                  runRiskValidation(next);
                }}
              >
                {preset.label}
              </button>
            ))}
          </div>

          <div className="grid grid-cols-1 md:grid-cols-4 gap-3">
            <div>
              <label className="kyc-field-label">Applicant Full Name</label>
              <input
                type="text"
                value={riskInput.fullName}
                onChange={(e) => setRiskInput((p) => ({ ...p, fullName: e.target.value }))}
                className="kyc-input"
              />
            </div>
            <div>
              <label className="kyc-field-label">Date of Birth</label>
              <input
                type="date"
                value={riskInput.dateOfBirth}
                onChange={(e) => setRiskInput((p) => ({ ...p, dateOfBirth: e.target.value }))}
                className="kyc-input"
              />
            </div>
            <div>
              <label className="kyc-field-label">OCR Confidence (%)</label>
              <input
                type="number"
                value={riskInput.ocrConfidence}
                onChange={(e) => setRiskInput((p) => ({ ...p, ocrConfidence: Number(e.target.value) }))}
                className="kyc-input"
              />
            </div>
            <div>
              <label className="kyc-field-label">Face Match (%)</label>
              <input
                type="number"
                value={riskInput.faceMatchConfidence}
                onChange={(e) => setRiskInput((p) => ({ ...p, faceMatchConfidence: Number(e.target.value) }))}
                className="kyc-input"
              />
            </div>
          </div>

          {riskResult && (
            <div className="kyc-inner-box space-y-3">
              <div className="kyc-inner-row">
                <span className="kyc-value-bold">Evaluated AML / Watchlist Score: {Number(riskResult.riskScore).toFixed(2)}</span>
                <RiskBadge level={riskResult.riskLevel} />
              </div>
              <div className="grid grid-cols-2 gap-3 text-xs">
                <div>
                  <span className="kyc-label-xs">PEP Screening</span>
                  <p className={riskResult.pepMatch ? "kyc-text-warn" : "kyc-text-pass"}>
                    {riskResult.pepMatch ? "PEP Match Flagged" : "Clean / No PEP Match"}
                  </p>
                </div>
                <div>
                  <span className="kyc-label-xs">OFAC/UN Sanctions</span>
                  <p className={riskResult.sanctionsMatch ? "kyc-text-fail" : "kyc-text-pass"}>
                    {riskResult.sanctionsMatch ? "Sanctions Watchlist Hit" : "Clear / Unrestricted"}
                  </p>
                </div>
              </div>
              <ul className="kyc-reasons-list">
                {(riskResult.reasons || []).map((r, idx) => (
                  <li key={idx}>
                    <span className="kyc-reason-dot" />
                    <span>{r}</span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}

      {/* Screen 5: Compliance Check */}
      {activeScreen === "compliance" && <ComplianceChecklist />}

      {/* Screen 6: Audit Integrity */}
      {activeScreen === "audit" && (
        <div className="space-y-5">
          <AuditIntegrityPanel />

          <div className="kyc-subpanel space-y-3">
            <div className="kyc-subpanel-header">
              <div className="kyc-subpanel-title">
                <KeyRound className="w-5 h-5 text-indigo-400" />
                <h3>Immutable KYC Audit Ledger (Append-Only SHA-256 Chain)</h3>
              </div>
              <button type="button" onClick={loadKycAudit} disabled={auditLoading} className="secondary-button" style={{ fontSize: "12px", padding: "6px 12px" }}>
                <RefreshCw className={`w-3.5 h-3.5 ${auditLoading ? "animate-spin" : ""}`} /> Refresh Feed
              </button>
            </div>

            {kycAuditData?.logs?.length ? (
              <div className="table-wrap">
                <table>
                  <thead>
                    <tr>
                      <th>Seq</th>
                      <th>Event Type</th>
                      <th>Actor</th>
                      <th>Details</th>
                      <th>SHA-256 Hash</th>
                    </tr>
                  </thead>
                  <tbody>
                    {kycAuditData.logs.slice(0, 10).map((entry) => (
                      <tr key={entry.id}>
                        <td className="font-mono">#{entry.id}</td>
                        <td><strong>{entry.eventType}</strong></td>
                        <td>{entry.performedBy}</td>
                        <td style={{ maxWidth: "340px", whiteSpace: "normal", fontSize: "12px" }}>{entry.details}</td>
                        <td className="font-mono text-xs" title={entry.hash}>
                          {entry.hash?.slice(0, 16)}…
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <p className="kyc-caption">Run validations or refresh to view live KYC audit log entries.</p>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
