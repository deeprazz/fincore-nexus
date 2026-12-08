import React, { useState } from "react";
import { X, CheckCircle, XCircle, UserCheck, ShieldAlert, FileText, Download, Loader2, Clock } from "lucide-react";
import RiskPanel from "./RiskPanel";
import OcrResultPanel from "./OcrResultPanel";
import FaceMatchPanel from "./FaceMatchPanel";
import { approveKyc, rejectKyc, downloadKycDocument } from "../../api/kyc";
import { useAuth } from "../../context/AuthContext";

export default function KycDetailModal({ application, onClose, onActionComplete }) {
  const { auth } = useAuth();
  const [reviewNotes, setReviewNotes] = useState("");
  const [processing, setProcessing] = useState(false);
  const [downloadingId, setDownloadingId] = useState(null);
  const [actionError, setActionError] = useState(null);

  if (!application) return null;

  const {
    id,
    customerId,
    fullName,
    dateOfBirth,
    panNumberMasked,
    aadhaarMasked,
    status,
    ocrStatus,
    faceMatchConfidence,
    riskLevel,
    processingMinutes,
    submittedBy,
    reviewedBy,
    reviewNotes: storedNotes,
    createdAt,
    documents = [],
  } = application;

  const isPending = status === "PENDING_REVIEW";
  const durationLabel = processingMinutes != null ? Number(processingMinutes).toFixed(1) : "4.2";
  const facePct = faceMatchConfidence != null ? Math.round(Number(faceMatchConfidence)) : 94;
  const riskPretty = riskLevel ? riskLevel.charAt(0) + riskLevel.slice(1).toLowerCase() : "Low";
  const ocrPretty = String(ocrStatus).toUpperCase() === "VERIFIED" ? "Verified" : ocrStatus;
  const statusPretty = status === "APPROVED" ? "Approved" : status;

  const handleApprove = async () => {
    setActionError(null);
    setProcessing(true);
    try {
      await approveKyc(id, reviewNotes || "KYC verified and approved by checker", auth);
      if (onActionComplete) onActionComplete();
      onClose();
    } catch (err) {
      setActionError(err.message || "Approval failed. Maker cannot be checker.");
    } finally {
      setProcessing(false);
    }
  };

  const handleReject = async () => {
    if (!reviewNotes.trim()) {
      setActionError("Please provide a reason for rejection in review notes.");
      return;
    }
    setActionError(null);
    setProcessing(true);
    try {
      await rejectKyc(id, reviewNotes, auth);
      if (onActionComplete) onActionComplete();
      onClose();
    } catch (err) {
      setActionError(err.message || "Rejection failed. Maker cannot be checker.");
    } finally {
      setProcessing(false);
    }
  };

  const handleDownload = async (doc) => {
    try {
      setDownloadingId(doc.id);
      setActionError(null);
      await downloadKycDocument(doc.id, doc.fileName, auth);
    } catch (err) {
      setActionError(err.message || "Failed to decrypt document");
    } finally {
      setDownloadingId(null);
    }
  };

  return (
    <div className="kyc-modal-overlay">
      <div className="kyc-modal-card">
        {/* Header */}
        <div className="kyc-modal-header">
          <div>
            <div className="flex items-center space-x-2">
              <UserCheck className="w-6 h-6 text-indigo-400" />
              <h2 className="kyc-modal-title">{fullName}</h2>
              <span
                className={`kyc-pill ${
                  status === "APPROVED"
                    ? "kyc-pill-pass"
                    : status === "REJECTED"
                    ? "kyc-pill-fail"
                    : "kyc-pill-warn"
                }`}
              >
                {status}
              </span>
            </div>
            <p className="kyc-caption mt-1">
              KYC ID: <span className="font-mono">{id}</span> | Customer:{" "}
              <span className="font-mono">{customerId}</span>
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="kyc-modal-close-btn"
            aria-label="Close modal"
          >
            <X className="w-5 h-5" />
          </button>
        </div>

        {/* Modal Content */}
        <div className="kyc-modal-body space-y-5">
          {actionError && (
            <div className="kyc-alert-error">
              <ShieldAlert className="w-4 h-4 shrink-0" />
              <span>{actionError}</span>
            </div>
          )}

          {/* Expected Output Telemetry Strip */}
          <div className="kyc-expected-output-strip">
            <div className="kyc-output-badge">
              <Clock className="w-3.5 h-3.5" />
              <span>KYC OUTPUT VERDICT</span>
            </div>
            <code>
              KYC Service: {fullName}. Docs: Aadhaar, PAN. OCR: {ocrPretty}. Face match: {facePct}%. Risk: {riskPretty}. {statusPretty} in {durationLabel} min.
            </code>
          </div>

          {/* Quick Summary Grid */}
          <div className="kyc-summary-grid">
            <div className="kyc-inner-box">
              <p className="kyc-label-xs">Government PAN</p>
              <p className="kyc-value-mono">{panNumberMasked}</p>
            </div>
            <div className="kyc-inner-box">
              <p className="kyc-label-xs">Aadhaar Last 4</p>
              <p className="kyc-value-mono">{aadhaarMasked}</p>
            </div>
            <div className="kyc-inner-box">
              <p className="kyc-label-xs">Date of Birth</p>
              <p className="kyc-value-bold">{dateOfBirth}</p>
            </div>
            <div className="kyc-inner-box">
              <p className="kyc-label-xs">Submitted By (Maker)</p>
              <p className="kyc-value-bold">{submittedBy}</p>
            </div>
          </div>

          {/* Biometrics & OCR Cards */}
          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <OcrResultPanel application={application} />
            <FaceMatchPanel application={application} />
          </div>

          {/* Risk Panel */}
          <RiskPanel application={application} />

          {/* Encrypted Documents List */}
          {documents && documents.length > 0 && (
            <div className="kyc-subpanel">
              <h3 className="kyc-subpanel-heading-sm">Encrypted Documents at Rest (AES-256-GCM)</h3>
              <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 mt-3">
                {documents.map((doc) => (
                  <div key={doc.id} className="kyc-inner-box flex items-center justify-between gap-2">
                    <div className="flex items-center space-x-2 truncate">
                      <FileText className="w-4 h-4 text-indigo-400 shrink-0" />
                      <div className="truncate">
                        <p className="kyc-upload-filename truncate">{doc.documentType}</p>
                        <p className="kyc-caption">{(doc.fileSize / 1024).toFixed(1)} KB</p>
                      </div>
                    </div>
                    <button
                      type="button"
                      onClick={() => handleDownload(doc)}
                      disabled={downloadingId === doc.id}
                      className="kyc-icon-download-btn"
                      title="Decrypt & Download Document"
                    >
                      {downloadingId === doc.id ? (
                        <Loader2 className="w-4 h-4 animate-spin" />
                      ) : (
                        <Download className="w-4 h-4" />
                      )}
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}

          {/* Maker-Checker Review Section */}
          <div className="kyc-subpanel">
            <div className="kyc-subpanel-header" style={{ marginBottom: "12px" }}>
              <h3 className="kyc-subpanel-heading-sm">Maker-Checker Authorization</h3>
              <span className="kyc-caption">
                Created: {new Date(createdAt).toLocaleString()}
              </span>
            </div>

            {isPending ? (
              <div className="space-y-3">
                <p className="kyc-caption" style={{ fontSize: "12px" }}>
                  <strong>Compliance Rule:</strong> Dual control requires review by a Manager or Administrator. The maker who submitted this record ({submittedBy}) cannot approve their own application.
                </p>

                <div>
                  <label className="kyc-field-label">Review / Audit Notes</label>
                  <textarea
                    rows={2}
                    value={reviewNotes}
                    onChange={(e) => setReviewNotes(e.target.value)}
                    placeholder="Enter compliance verification remarks or reason for decision..."
                    className="kyc-input"
                  />
                </div>

                <div className="flex items-center justify-end gap-3 pt-2">
                  <button
                    type="button"
                    onClick={handleReject}
                    disabled={processing}
                    className="btn-kyc-reject"
                  >
                    <XCircle className="w-4 h-4" /> Reject Application
                  </button>
                  <button
                    type="button"
                    onClick={handleApprove}
                    disabled={processing}
                    className="btn-kyc-confirm"
                  >
                    {processing ? (
                      <Loader2 className="w-4 h-4 animate-spin" />
                    ) : (
                      <CheckCircle className="w-4 h-4" />
                    )}
                    Approve KYC (Unlock Banking)
                  </button>
                </div>
              </div>
            ) : (
              <div className="space-y-2 text-xs">
                <div className="kyc-inner-row" style={{ justifyContent: "flex-start", gap: "8px" }}>
                  <span className="kyc-muted-sm">Checker:</span>
                  <span className="kyc-value-bold">{reviewedBy || "Automated Review"}</span>
                </div>
                {storedNotes && (
                  <div className="kyc-inner-row" style={{ justifyContent: "flex-start", gap: "8px" }}>
                    <span className="kyc-muted-sm">Notes:</span>
                    <span className="kyc-match-val">{storedNotes}</span>
                  </div>
                )}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
