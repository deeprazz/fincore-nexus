import React from "react";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import KycValidationWorkbench from "../features/kyc/KycValidationWorkbench";
import * as kycApi from "../api/kyc";

vi.mock("../context/AuthContext", async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    useAuth: () => ({ auth: { username: "manager", password: "Manager@123", role: "MANAGER" } }),
  };
});

describe("Milestone 4 KycValidationWorkbench (6 Validation Screens)", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("renders all 6 validation screen tabs and executes Document OCR check", async () => {
    vi.spyOn(kycApi, "validateKycOcr").mockResolvedValue({
      passed: true,
      ocrStatus: "VERIFIED",
      combinedConfidence: 97.5,
      panValidFormat: true,
      panMasked: "ABCXXXX34F",
      panConfidence: 98.4,
      aadhaarValidVerhoeff: true,
      aadhaarMasked: "XXXX-XXXX-1012",
      aadhaarConfidence: 96.6,
      notes: "PAN & Aadhaar OCR verified",
    });

    render(<KycValidationWorkbench />);

    expect(screen.getByText("1. Document OCR")).toBeInTheDocument();
    expect(screen.getByText("2. Face Match Accuracy")).toBeInTheDocument();
    expect(screen.getByText("3. Liveness Detection")).toBeInTheDocument();
    expect(screen.getByText("4. Risk Scoring")).toBeInTheDocument();
    expect(screen.getByText("5. Compliance Check")).toBeInTheDocument();
    expect(screen.getByText("6. Audit Integrity")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: /Run OCR Check/i }));

    await waitFor(() => {
      expect(screen.getByText(/VERIFIED \(97.5%\)/i)).toBeInTheDocument();
    });
  });

  it("switches to Face Match Accuracy, Liveness Detection, Risk Scoring, Compliance, and Audit screens", async () => {
    vi.spyOn(kycApi, "validateKycFaceMatch").mockResolvedValue({
      matched: true,
      confidenceScore: 94.2,
      threshold: 80.0,
      provider: "FinCore Biometric Engine v2",
      details: "Landmark match 94.20%",
    });
    vi.spyOn(kycApi, "validateKycLiveness").mockResolvedValue({
      verified: true,
      challengeCompleted: "EYE_BLINK",
      antiSpoofScore: 98.2,
      details: "Optical blink confirmed",
    });
    vi.spyOn(kycApi, "validateKycRisk").mockResolvedValue({
      riskLevel: "LOW",
      riskScore: 0.05,
      pepMatch: false,
      sanctionsMatch: false,
      reasons: ["Standard low-risk profile"],
    });
    vi.spyOn(kycApi, "getPciDssReport").mockResolvedValue({
      totalControls: 6,
      passedControls: 6,
      complianceScore: 100,
      fullyCompliant: true,
      controls: [],
    });
    vi.spyOn(kycApi, "verifyAuditIntegrity").mockResolvedValue({
      overallValid: true,
      kycAuditChain: { valid: true, totalEntries: 2 },
    });
    vi.spyOn(kycApi, "getKycAuditLogs").mockResolvedValue({
      verification: { valid: true, totalEntries: 2 },
      logs: [{ id: 1, eventType: "KYC_APPLICATION_APPROVED", performedBy: "manager", details: "Approved", hash: "abc1234567890" }],
    });

    render(<KycValidationWorkbench />);

    fireEvent.click(screen.getByText("2. Face Match Accuracy"));
    fireEvent.click(screen.getByRole("button", { name: /Run Face Match/i }));
    await waitFor(() => expect(screen.getByText(/MATCHED · 94.20%/i)).toBeInTheDocument());

    fireEvent.click(screen.getByText("3. Liveness Detection"));
    fireEvent.click(screen.getByRole("button", { name: /Verify Liveness/i }));
    await waitFor(() => expect(screen.getByText(/LIVENESS CONFIRMED/i)).toBeInTheDocument());

    fireEvent.click(screen.getByText("4. Risk Scoring"));
    fireEvent.click(screen.getByRole("button", { name: /Compute Risk Score/i }));
    await waitFor(() => expect(screen.getByText("Low Risk")).toBeInTheDocument());

    fireEvent.click(screen.getByText("5. Compliance Check"));
    await waitFor(() => expect(screen.getByText("PCI-DSS Regulatory Self-Assessment")).toBeInTheDocument());

    fireEvent.click(screen.getByText("6. Audit Integrity"));
    await waitFor(() => expect(screen.getByText("Cryptographic Audit Chain Integrity")).toBeInTheDocument());
  });
});
