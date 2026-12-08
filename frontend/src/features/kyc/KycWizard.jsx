import React, { useState } from "react";
import { ArrowRight, ArrowLeft, CheckCircle2, AlertCircle, Loader2, ShieldCheck } from "lucide-react";
import DocumentUpload from "./DocumentUpload";
import WebcamCapture from "./WebcamCapture";
import { onboardKyc } from "../../api/kyc";
import { useAuth } from "../../context/AuthContext";
import { playValidationTick, playSuccessChime } from "../../utils/soundEffects";

export default function KycWizard({ customers = [], onSuccess, onCancel }) {
  const { auth } = useAuth();
  const [step, setStep] = useState(1);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);

  // Form state (defaulting to valid Verhoeff checksum Aadhaar: 987654321012)
  const [formData, setFormData] = useState({
    customerId: "a0000000-0000-0000-0000-000000000001",
    fullName: "Jane Doe",
    dateOfBirth: "1994-08-19",
    panNumber: "ABCDE1234F",
    aadhaarNumber: "987654321012",
    livenessChallenge: "EYE_BLINK",
  });

  const [panFile, setPanFile] = useState(null);
  const [aadhaarFile, setAadhaarFile] = useState(null);
  const [selfieFile, setSelfieFile] = useState(null);

  const handleChange = (e) => {
    const { name, value } = e.target;
    setFormData((prev) => ({ ...prev, [name]: value }));
  };

  const handleCustomerPreset = (e) => {
    const selectedId = e.target.value;
    const match = customers.find((c) => c.id === selectedId);
    if (match) {
      setFormData((prev) => ({
        ...prev,
        customerId: match.id,
        fullName: match.name || prev.fullName,
        panNumber: match.panNumber || prev.panNumber,
        aadhaarNumber: match.aadhaarNumber || prev.aadhaarNumber,
      }));
    } else if (selectedId) {
      setFormData((prev) => ({ ...prev, customerId: selectedId }));
    }
  };

  const generateCustomerUuid = () => {
    const uuid =
      typeof crypto !== "undefined" && typeof crypto.randomUUID === "function"
        ? crypto.randomUUID()
        : "xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx".replace(/[xy]/g, (c) => {
            const r = (Math.random() * 16) | 0;
            const v = c === "x" ? r : (r & 0x3) | 0x8;
            return v.toString(16);
          });
    setFormData((prev) => ({ ...prev, customerId: uuid }));
  };

  const validateStep1 = () => {
    const cid = formData.customerId.trim();
    if (!cid) return "Customer ID is required";
    if (!/^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$/.test(cid)) {
      return "Customer ID must be a valid UUID (click 'New UUID' to generate one)";
    }
    if (!formData.fullName.trim()) return "Full name is required";
    if (!formData.dateOfBirth) return "Date of birth is required";
    const pan = formData.panNumber.trim().toUpperCase();
    if (!/^[A-Z]{5}[0-9]{4}[A-Z]$/.test(pan)) {
      return "PAN must be 10 characters matching [A-Z]{5}[0-9]{4}[A-Z] (e.g., ABCDE1234F)";
    }
    const cleanAadhaar = formData.aadhaarNumber.replace(/[\s-]/g, "");
    if (!/^[0-9]{12}$/.test(cleanAadhaar)) {
      return "Aadhaar number must be exactly 12 digits (e.g., 987654321012)";
    }
    return null;
  };

  const handleNext = () => {
    setError(null);
    if (step === 1) {
      const err = validateStep1();
      if (err) {
        setError(err);
        return;
      }
    }
    playValidationTick(step + 1);
    setStep((prev) => prev + 1);
  };

  const handlePrev = () => {
    setError(null);
    setStep((prev) => prev - 1);
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError(null);
    setSubmitting(true);

    try {
      const data = new FormData();
      data.append("customerId", formData.customerId);
      data.append("fullName", formData.fullName);
      data.append("dateOfBirth", formData.dateOfBirth);
      data.append("panNumber", formData.panNumber.toUpperCase());
      data.append("aadhaarNumber", formData.aadhaarNumber.replace(/[\s-]/g, ""));
      data.append("livenessChallenge", formData.livenessChallenge);

      if (panFile) data.append("panFile", panFile);
      if (aadhaarFile) data.append("aadhaarFile", aadhaarFile);
      if (selfieFile) data.append("selfieFile", selfieFile);

      const res = await onboardKyc(data, auth);
      playSuccessChime();
      if (onSuccess) onSuccess(res);
    } catch (err) {
      setError(err.message || "KYC onboarding failed. Please check the identification values.");
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="kyc-wizard-card">
      {/* Stepper Header */}
      <div className="kyc-wizard-header">
        <div>
          <h2 className="kyc-modal-title">New Customer KYC Onboarding</h2>
          <p className="kyc-caption">
            Maker submission workflow · Dual OCR (PAN + Aadhaar) · Biometrics · AES-256-GCM Encryption
          </p>
        </div>
        <div className="kyc-step-pills">
          <span className={`kyc-step-pill ${step === 1 ? "active" : ""}`}>1. Identity</span>
          <span className="kyc-muted-sm">/</span>
          <span className={`kyc-step-pill ${step === 2 ? "active" : ""}`}>2. Documents</span>
          <span className="kyc-muted-sm">/</span>
          <span className={`kyc-step-pill ${step === 3 ? "active" : ""}`}>3. Biometrics</span>
        </div>
      </div>

      {error && (
        <div className="kyc-alert-error mb-4">
          <AlertCircle className="w-4 h-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      {/* Step 1: Identity Information */}
      {step === 1 && (
        <div className="space-y-4">
          {customers.length > 0 && (
            <div>
              <label className="kyc-field-label">Quick-Select Registered Core Customer (Optional)</label>
              <select
                value={customers.some((c) => c.id === formData.customerId) ? formData.customerId : ""}
                onChange={handleCustomerPreset}
                className="kyc-input"
              >
                <option value="">-- Enter custom Customer UUID or select existing customer --</option>
                {customers.map((c) => (
                  <option key={c.id} value={c.id}>
                    {c.name} ({c.email}) — KYC: {c.kycStatus}
                  </option>
                ))}
              </select>
            </div>
          )}

          <div>
            <div className="flex items-center justify-between gap-2 mb-1">
              <label className="kyc-field-label" style={{ marginBottom: 0 }}>Customer UUID</label>
              <button
                type="button"
                onClick={generateCustomerUuid}
                className="secondary-button"
                style={{ fontSize: "11px", padding: "3px 9px", minHeight: "24px" }}
              >
                New UUID
              </button>
            </div>
            <input
              type="text"
              name="customerId"
              value={formData.customerId}
              onChange={handleChange}
              placeholder="e.g. a0000000-0000-0000-0000-000000000001"
              className="kyc-input font-mono"
            />
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div>
              <label className="kyc-field-label">Full Legal Name</label>
              <input
                type="text"
                name="fullName"
                value={formData.fullName}
                onChange={handleChange}
                placeholder="As per Government ID"
                className="kyc-input"
              />
            </div>
            <div>
              <label className="kyc-field-label">Date of Birth</label>
              <input
                type="date"
                name="dateOfBirth"
                value={formData.dateOfBirth}
                onChange={handleChange}
                className="kyc-input"
              />
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            <div>
              <label className="kyc-field-label">PAN Number</label>
              <input
                type="text"
                name="panNumber"
                maxLength={10}
                value={formData.panNumber}
                onChange={handleChange}
                placeholder="e.g. ABCDE1234F"
                className="kyc-input font-mono uppercase"
              />
              <p className="kyc-caption mt-1">10 alphanumeric chars. Stored masked (PCI-DSS 3.4).</p>
            </div>
            <div>
              <label className="kyc-field-label">Aadhaar Number (Verhoeff Validated)</label>
              <input
                type="text"
                name="aadhaarNumber"
                maxLength={14}
                value={formData.aadhaarNumber}
                onChange={handleChange}
                placeholder="e.g. 987654321012"
                className="kyc-input font-mono"
              />
              <p className="kyc-caption mt-1">12-digit number verified by Verhoeff checksum.</p>
            </div>
          </div>
        </div>
      )}

      {/* Step 2: Document Upload */}
      {step === 2 && (
        <div className="space-y-4">
          <div className="kyc-security-note">
            <ShieldCheck className="w-4 h-4 text-emerald-400 shrink-0" />
            <span>
              Uploaded PAN &amp; Aadhaar files are run through FinCore Dual OCR and encrypted at rest using <strong>AES-256-GCM</strong> with unique 12-byte IVs.
            </span>
          </div>

          <DocumentUpload
            label="Government PAN Card (Front)"
            description="Clear image or PDF of PAN card for Neural OCR extraction."
            file={panFile}
            onChange={setPanFile}
          />

          <DocumentUpload
            label="Aadhaar Card (Front / Back)"
            description="Aadhaar identity proof. Only last 4 digits persisted; raw file AES-encrypted."
            file={aadhaarFile}
            onChange={setAadhaarFile}
          />
        </div>
      )}

      {/* Step 3: Biometrics & Liveness */}
      {step === 3 && (
        <div className="space-y-4">
          <div>
            <label className="kyc-field-label">Liveness Challenge Protocol</label>
            <select
              name="livenessChallenge"
              value={formData.livenessChallenge}
              onChange={handleChange}
              className="kyc-input"
            >
              <option value="EYE_BLINK">Blink Twice Challenge (Optical Micro-movement)</option>
              <option value="HEAD_TURN">Head Rotation Challenge (3D Angular Landmark)</option>
              <option value="SMILE_CHALLENGE">Natural Smile Micro-Dynamics Challenge</option>
            </select>
          </div>

          <WebcamCapture
            challenge={formData.livenessChallenge}
            onCapture={setSelfieFile}
          />
        </div>
      )}

      {/* Form Navigation Actions */}
      <div className="kyc-wizard-footer">
        {step > 1 ? (
          <button type="button" onClick={handlePrev} className="secondary-button">
            <ArrowLeft className="w-3.5 h-3.5" /> Back
          </button>
        ) : (
          <button type="button" onClick={onCancel} className="secondary-button">
            Cancel
          </button>
        )}

        {step < 3 ? (
          <button type="button" onClick={handleNext} className="primary-button">
            Continue <ArrowRight className="w-3.5 h-3.5" />
          </button>
        ) : (
          <button
            type="button"
            onClick={handleSubmit}
            disabled={submitting}
            className="btn-kyc-confirm"
            style={{ padding: "9px 18px", fontSize: "13px" }}
          >
            {submitting ? (
              <>
                <Loader2 className="w-4 h-4 animate-spin" /> Verifying &amp; Onboarding...
              </>
            ) : (
              <>
                <CheckCircle2 className="w-4 h-4" /> Submit KYC Application
              </>
            )}
          </button>
        )}
      </div>
    </div>
  );
}
