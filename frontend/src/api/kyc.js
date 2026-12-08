import { apiRequest } from "./client";
import { API_BASE_URL } from "../utils/constants";

export async function onboardKyc(formData, auth = null) {
  const opts = {
    method: "POST",
    body: formData,
  };
  return auth ? apiRequest("/kyc/onboard", opts, auth) : apiRequest("/kyc/onboard", opts);
}

export async function approveKyc(id, notes, auth = null) {
  const opts = {
    method: "POST",
    body: JSON.stringify({ notes }),
  };
  return auth
    ? apiRequest(`/kyc/${encodeURIComponent(id)}/approve`, opts, auth)
    : apiRequest(`/kyc/${encodeURIComponent(id)}/approve`, opts);
}

export async function rejectKyc(id, notes, auth = null) {
  const opts = {
    method: "POST",
    body: JSON.stringify({ notes }),
  };
  return auth
    ? apiRequest(`/kyc/${encodeURIComponent(id)}/reject`, opts, auth)
    : apiRequest(`/kyc/${encodeURIComponent(id)}/reject`, opts);
}

export async function getKycApplications(auth = null) {
  return auth ? apiRequest("/kyc", {}, auth) : apiRequest("/kyc");
}

export async function getPendingKycApplications(auth = null) {
  return auth ? apiRequest("/kyc/pending", {}, auth) : apiRequest("/kyc/pending");
}

export async function getKycApplication(id, auth = null) {
  return auth ? apiRequest(`/kyc/${encodeURIComponent(id)}`, {}, auth) : apiRequest(`/kyc/${encodeURIComponent(id)}`);
}

export async function getKycSummary(auth = null) {
  return auth ? apiRequest("/kyc/summary", {}, auth) : apiRequest("/kyc/summary");
}

export async function validateKycOcr(formData, auth = null) {
  const opts = { method: "POST", body: formData };
  return auth ? apiRequest("/kyc/validate/ocr", opts, auth) : apiRequest("/kyc/validate/ocr", opts);
}

export async function validateKycFaceMatch(formData, auth = null) {
  const opts = { method: "POST", body: formData };
  return auth ? apiRequest("/kyc/validate/face-match", opts, auth) : apiRequest("/kyc/validate/face-match", opts);
}

export async function validateKycLiveness(formData, auth = null) {
  const opts = { method: "POST", body: formData };
  return auth ? apiRequest("/kyc/validate/liveness", opts, auth) : apiRequest("/kyc/validate/liveness", opts);
}

export async function validateKycRisk(payload, auth = null) {
  const opts = { method: "POST", body: JSON.stringify(payload) };
  return auth ? apiRequest("/kyc/validate/risk", opts, auth) : apiRequest("/kyc/validate/risk", opts);
}

export async function getKycAuditLogs(auth = null) {
  return auth ? apiRequest("/kyc/audit", {}, auth) : apiRequest("/kyc/audit");
}

export async function getPciDssReport(auth = null) {
  return auth ? apiRequest("/compliance/pci-dss", {}, auth) : apiRequest("/compliance/pci-dss");
}

export async function verifyAuditIntegrity(auth = null) {
  return auth ? apiRequest("/compliance/audit/verify", {}, auth) : apiRequest("/compliance/audit/verify");
}

export async function downloadKycDocument(documentId, fileName = "document", auth = null) {
  let effectiveAuth = auth;
  if (!effectiveAuth && typeof window !== "undefined") {
    try {
      const stored = sessionStorage.getItem("fincore_auth");
      if (stored) effectiveAuth = JSON.parse(stored);
    } catch {
      // ignore
    }
  }
  const headers = effectiveAuth?.token
    ? { Authorization: `Bearer ${effectiveAuth.token}` }
    : effectiveAuth?.username && effectiveAuth?.password
    ? { Authorization: `Basic ${btoa(`${effectiveAuth.username}:${effectiveAuth.password}`)}` }
    : {};

  const base = API_BASE_URL ? API_BASE_URL.replace(/\/api\/?$/, "") : "";
  const response = await fetch(`${base}/api/kyc/documents/${encodeURIComponent(documentId)}/download`, { headers });
  if (!response.ok) {
    throw new Error(`Failed to decrypt document (HTTP ${response.status})`);
  }
  const blob = await response.blob();
  const url = URL.createObjectURL(blob);
  const link = document.createElement("a");
  link.href = url;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  document.body.removeChild(link);
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
