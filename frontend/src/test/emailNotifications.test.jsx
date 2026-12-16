import React from "react";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { PortalStatements } from "../features/customer-portal/PortalStatements";
import EmailLogsPage from "../features/notifications/EmailLogsPage";
import LoginPage from "../features/auth/LoginPage";
import { ThemeProvider } from "../context/ThemeContext";
import * as portalApi from "../api/portal";
import * as notificationsApi from "../api/notifications";

const mockLogin = vi.fn();
const mockRequestLoginOtp = vi.fn();
const mockVerifyLoginOtp = vi.fn();

const mockAuthState = {
  auth: { username: "ankit@gmail.com", role: "CUSTOMER", customerId: "cust-1" },
  customerPortal: {
    customerId: "cust-1",
    kycStatus: "VERIFIED",
    accounts: [{ id: "acc-1", accountNumber: "1000-0000-0001", balance: 15000 }],
  },
  login: mockLogin,
  requestLoginOtp: mockRequestLoginOtp,
  verifyLoginOtp: mockVerifyLoginOtp,
  isKeycloakMode: false,
};

const mockSetError = vi.fn();
const mockSetSuccess = vi.fn();

vi.mock("../context/AuthContext", async (importOriginal) => {
  const actual = await importOriginal();
  return {
    ...actual,
    useAuth: () => mockAuthState,
  };
});

vi.mock("../context/ToastContext", () => ({
  useToast: () => ({ setError: mockSetError, setSuccess: mockSetSuccess }),
}));

describe("Customer Statement Email & Staff Email Audit Logs UI", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
    mockSetError.mockReset();
    mockSetSuccess.mockReset();
  });

  it("renders 'Email me this statement' button and submits selected date range", async () => {
    mockAuthState.auth = { username: "ankit@gmail.com", role: "CUSTOMER", customerId: "cust-1" };
    const emailSpy = vi.spyOn(portalApi, "emailPortalStatement").mockResolvedValue({
      message: "Statement PDF email queued for delivery.",
      maskedEmail: "an***@gmail.com",
      maskedAccount: "XXXX-XXXX-0001",
      transactionCount: 3,
    });

    const { container } = render(<PortalStatements />);

    const dateInputs = container.querySelectorAll('input[type="date"]');
    fireEvent.change(dateInputs[0], { target: { value: "2026-12-01" } });
    fireEvent.change(dateInputs[1], { target: { value: "2026-12-09" } });

    const emailBtn = screen.getByRole("button", { name: /Email me this statement/i });
    fireEvent.click(emailBtn);

    await waitFor(() => {
      expect(emailSpy).toHaveBeenCalledWith("acc-1", "2026-12-01", "2026-12-09", mockAuthState.auth);
    });
    expect(mockSetSuccess).toHaveBeenCalledWith(expect.stringContaining("an***@gmail.com"));
  });

  it("renders staff email_log table and triggers month-end batch for ADMIN", async () => {
    mockAuthState.auth = { username: "admin", role: "ADMIN" };
    vi.spyOn(notificationsApi, "getEmailLogs").mockResolvedValue([
      {
        id: "email-1",
        emailType: "TRANSACTION_ALERT",
        recipientEmail: "an***@gmail.com",
        subject: "FinCore Nexus Alert: Credit (Deposit) of INR 5,000.00",
        maskedAccount: "XXXX-XXXX-0001",
        referenceId: "ref-1234",
        hasAttachment: false,
        status: "SENT",
        provider: "mailpit-smtp",
        createdAt: "2026-12-09T12:00:00Z",
      },
      {
        id: "email-2",
        emailType: "MONTH_END_STATEMENT",
        recipientEmail: "an***@gmail.com",
        subject: "FinCore Nexus Monthly Statement — December 2026",
        maskedAccount: "XXXX-XXXX-0001",
        referenceId: "2026-12-01..2026-12-31",
        hasAttachment: true,
        attachmentName: "fincore-statement-XXXX-XXXX-0001.pdf",
        status: "SENT",
        provider: "mailpit-smtp",
        createdAt: "2026-12-09T12:05:00Z",
      },
    ]);
    const triggerSpy = vi.spyOn(notificationsApi, "triggerMonthEndStatements").mockResolvedValue({
      month: "2026-12",
      statementsQueued: 2,
    });

    render(<EmailLogsPage />);

    await waitFor(() => {
      expect(screen.getByText(/FinCore Nexus Alert: Credit/i)).toBeInTheDocument();
      expect(screen.getByText(/FinCore Nexus Monthly Statement/i)).toBeInTheDocument();
    });

    const triggerBtn = screen.getByRole("button", { name: /Trigger Month-End Demo/i });
    fireEvent.click(triggerBtn);

    await waitFor(() => {
      expect(triggerSpy).toHaveBeenCalled();
    });
    expect(mockSetSuccess).toHaveBeenCalledWith(expect.stringContaining("2 statement PDFs"));
  });

  it("executes 2-step customer login OTP flow on LoginPage", async () => {
    mockRequestLoginOtp.mockReset().mockResolvedValue({
      challengeId: "chal-123",
      maskedEmail: "an***@gmail.com",
      expiresInSeconds: 300,
    });
    mockVerifyLoginOtp.mockReset().mockResolvedValue({
      role: "CUSTOMER",
      portalData: { customerId: "cust-1" },
    });

    const { container } = render(
      <ThemeProvider>
        <MemoryRouter>
          <LoginPage />
        </MemoryRouter>
      </ThemeProvider>
    );

    const customerTab = screen.getByRole("button", { name: /Customer Banking/i });
    fireEvent.click(customerTab);

    const textInput = container.querySelector('input:not([type="password"])');
    const passInput = container.querySelector('input[type="password"]');
    fireEvent.change(textInput, { target: { value: "ankit@gmail.com" } });
    fireEvent.change(passInput, { target: { value: "Customer@123" } });

    fireEvent.click(screen.getByRole("button", { name: /Send Login OTP/i }));

    await waitFor(() => {
      expect(mockRequestLoginOtp).toHaveBeenCalledWith("ankit@gmail.com", "Customer@123");
    });

    const otpInput = await screen.findByLabelText(/6-Digit Verification Code/i);
    expect(screen.getByRole("link", { name: /Open Mailpit Inbox/i })).toHaveAttribute("href", "http://localhost:8025");

    fireEvent.change(otpInput, { target: { value: "482915" } });
    fireEvent.click(screen.getByRole("button", { name: /Verify OTP & Sign in/i }));

    await waitFor(() => {
      expect(mockVerifyLoginOtp).toHaveBeenCalledWith("ankit@gmail.com", "Customer@123", "chal-123", "482915");
    });
  });
});
