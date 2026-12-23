import React, { useState, useEffect } from "react";
import { Link, useNavigate, useLocation } from "react-router-dom";
import { Landmark, ShieldCheck, CheckCircle2 } from "lucide-react";
import { useAuth } from "../../context/AuthContext";
import ThemeToggle from "../../components/ui/ThemeToggle";

export function LoginPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const { login, isKeycloakMode, loginWithKeycloak } = useAuth();

  const [activeTab, setActiveTab] = useState(
    location.state?.registeredEmail ? "customer" : "staff"
  );
  const [username, setUsername] = useState(
    location.state?.registeredEmail || "teller"
  );
  const [password, setPassword] = useState(
    location.state?.registeredEmail ? "" : "Teller@123"
  );
  const [successMsg, setSuccessMsg] = useState(location.state?.message || "");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (location.state?.registeredEmail) {
      setActiveTab("customer");
      setUsername(location.state.registeredEmail);
      setPassword("");
    }
  }, [location.state]);

  const handleTabChange = (tab) => {
    setActiveTab(tab);
    setError("");
    setSuccessMsg("");
    if (tab === "staff") {
      setUsername("teller");
      setPassword("Teller@123");
    } else {
      setUsername(location.state?.registeredEmail || "");
      setPassword("");
    }
  };

  const { requestLoginOtp, verifyLoginOtp } = useAuth();
  const [otpChallenge, setOtpChallenge] = useState(null);
  const [otpCode, setOtpCode] = useState("");

  const showOtpStep = activeTab === "customer" && Boolean(otpChallenge);

  async function handleResendOtp() {
    setError("");
    setLoading(true);
    try {
      const challenge = await requestLoginOtp(username, password);
      setOtpChallenge(challenge);
      setOtpCode("");
    } catch (err) {
      setError(err.message || "Unable to resend OTP. Please try again.");
    } finally {
      setLoading(false);
    }
  }

  function handleCancelOtp() {
    setOtpChallenge(null);
    setOtpCode("");
    setError("");
  }

  async function handleSubmit(e) {
    e.preventDefault();
    setError("");
    setLoading(true);
    try {
      if (activeTab === "customer") {
        if (!otpChallenge) {
          const challenge = await requestLoginOtp(username, password);
          setOtpChallenge(challenge);
          setOtpCode("");
          return;
        }
        await verifyLoginOtp(username, password, otpChallenge.challengeId, otpCode);
        navigate("/portal");
        return;
      }

      const res = await login(username, password);
      if (res.role === "CUSTOMER") {
        navigate("/portal");
      } else {
        navigate("/");
      }
    } catch (err) {
      setError(err.message || "Invalid credentials. Please verify username and password.");
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="login-shell">
      <div className="login-theme-bar">
        <ThemeToggle />
      </div>

      <form className="login-card" onSubmit={handleSubmit}>
        <div className="login-brand-header">
          <div className="brand-mark login-mark">
            <Landmark size={24} />
          </div>
          <div>
            <div className="brand-name">FinCore Nexus</div>
            <div className="brand-subtitle">Digital Banking Platform</div>
          </div>
        </div>

        {/* Role Selector Tabs */}
        <div className="login-role-tabs">
          <button
            type="button"
            className={`login-role-tab ${activeTab === "staff" ? "active" : ""}`}
            onClick={() => handleTabChange("staff")}
          >
            Staff Portal
          </button>
          <button
            type="button"
            className={`login-role-tab ${activeTab === "customer" ? "active" : ""}`}
            onClick={() => handleTabChange("customer")}
          >
            Customer Banking
          </button>
        </div>

        {successMsg && (
          <div
            className="alert-success"
            style={{
              display: "flex",
              alignItems: "center",
              gap: "8px",
              padding: "10px 14px",
              background: "rgba(16, 185, 129, 0.15)",
              border: "1px solid rgba(16, 185, 129, 0.4)",
              color: "#10b981",
              borderRadius: "8px",
              fontSize: "12px",
              marginBottom: "12px",
            }}
          >
            <CheckCircle2 size={16} style={{ flexShrink: 0 }} />
            <span>{successMsg}</span>
          </div>
        )}

        {error && <div className="alert-error">{error}</div>}

        <label>
          {activeTab === "staff" ? "Staff Username / ID" : "Email Address"}
          <input
            autoComplete="username"
            value={username}
            onChange={(e) => setUsername(e.target.value)}
            placeholder={activeTab === "staff" ? "teller" : "name@example.com"}
            required
            disabled={loading}
          />
        </label>

        <label>
          Password
          <input
            type="password"
            autoComplete="current-password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            placeholder="••••••••"
            required
            disabled={loading}
          />
        </label>

        {isKeycloakMode && (
          <div style={{ marginBottom: "16px" }}>
            <button
              type="button"
              className="primary-button"
              style={{ width: "100%", background: "linear-gradient(135deg, #4f46e5, #4338ca)" }}
              onClick={loginWithKeycloak}
            >
              Sign in with Keycloak (SSO / PKCE)
            </button>
            <div style={{ textAlign: "center", margin: "10px 0", color: "var(--muted)", fontSize: "11px" }}>
              ── OR LOCAL BASIC AUTH ──
            </div>
          </div>
        )}

        {showOtpStep && (
          <div
            style={{
              padding: "14px",
              borderRadius: "10px",
              border: "1px solid var(--border-color, #27272a)",
              background: "var(--surface-color, rgba(161, 161, 170, 0.08))",
              marginBottom: "12px",
            }}
          >
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: "8px", marginBottom: "6px" }}>
              <strong style={{ fontSize: "0.9rem" }}>Two-Step Verification (Mailpit OTP)</strong>
              <a
                href="http://localhost:8025"
                target="_blank"
                rel="noreferrer"
                style={{ fontSize: "0.8rem", fontWeight: 600, color: "var(--text-primary)", textDecoration: "none" }}
              >
                Open Mailpit Inbox
              </a>
            </div>
            <p style={{ margin: "0 0 10px", fontSize: "0.82rem", color: "#71717a" }}>
              Enter the 6-digit OTP sent to <strong>{otpChallenge.maskedEmail}</strong>. Valid for {Math.max(1, Math.round((otpChallenge.expiresInSeconds || 300) / 60))} min.
            </p>
            <label htmlFor="login-otp-input" style={{ display: "block", fontSize: "0.82rem", fontWeight: 600, marginBottom: "4px" }}>
              6-Digit Verification Code
            </label>
            <input
              id="login-otp-input"
              type="text"
              inputMode="numeric"
              autoComplete="one-time-code"
              maxLength={6}
              required
              autoFocus
              value={otpCode}
              onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
              placeholder="e.g. 482915"
              style={{
                width: "100%",
                letterSpacing: "0.35em",
                fontWeight: 700,
                fontSize: "1.1rem",
                textAlign: "center",
                marginBottom: "10px",
              }}
            />
            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", gap: "8px" }}>
              <button
                type="button"
                className="secondary-button"
                onClick={handleResendOtp}
                disabled={loading}
                style={{ padding: "6px 10px", fontSize: "0.8rem" }}
              >
                Resend OTP
              </button>
              <button
                type="button"
                className="secondary-button"
                onClick={handleCancelOtp}
                disabled={loading}
                style={{ padding: "6px 10px", fontSize: "0.8rem" }}
              >
                Change account
              </button>
            </div>
          </div>
        )}

        <button className="primary-button login-submit" type="submit" disabled={loading || (showOtpStep && otpCode.length !== 6)}>
          {loading
            ? showOtpStep
              ? "Verifying OTP..."
              : activeTab === "customer"
                ? "Sending OTP..."
                : "Authenticating..."
            : activeTab === "staff"
              ? "Sign in to Staff Workspace"
              : showOtpStep
                ? "Verify OTP & Sign in"
                : "Send Login OTP"}
        </button>

        <div className="login-quick-demo">
          <span className="quick-demo-label">Quick Sign-in:</span>
          <button
            type="button"
            className="quick-demo-pill"
            onClick={() => handleTabChange("staff")}
          >
            Staff (teller)
          </button>
          <button
            type="button"
            className="quick-demo-pill"
            onClick={() => {
              setActiveTab("staff");
              setUsername("manager");
              setPassword("Manager@123");
            }}
          >
            Manager (manager)
          </button>
          <button
            type="button"
            className="quick-demo-pill"
            onClick={() => {
              setActiveTab("customer");
              setUsername("kriti@gmail.com");
              setPassword("Customer@123");
            }}
          >
            Customer (kriti)
          </button>
          <button
            type="button"
            className="quick-demo-pill"
            onClick={() => {
              setActiveTab("customer");
              setUsername("ankit@gmail.com");
              setPassword("Customer@123");
            }}
          >
            Customer (ankit)
          </button>
        </div>

        <div className="login-footer-row">
          <span className="login-secure-note">
            <ShieldCheck size={14} className="text-emerald-500" /> 256-bit Encrypted Session
          </span>
          <Link to="/register" className="text-button text-xs">
            New customer registration
          </Link>
        </div>
      </form>
    </div>
  );
}

export default LoginPage;
