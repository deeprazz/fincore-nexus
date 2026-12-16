import React, { useState, useEffect, useCallback } from "react";
import { Mail, RefreshCw, Paperclip, CalendarClock } from "lucide-react";
import { getEmailLogs, triggerMonthEndStatements } from "../../api/notifications";
import { useAuth } from "../../context/AuthContext";
import { useToast } from "../../context/ToastContext";
import Card from "../../components/ui/Card";

const TYPE_FILTERS = [
  { id: "ALL", label: "All Emails" },
  { id: "LOGIN_OTP", label: "Login OTP" },
  { id: "LOGIN_ALERT", label: "Login Alerts" },
  { id: "TRANSACTION_ALERT", label: "Transaction Alerts" },
  { id: "MONTH_END_STATEMENT", label: "Month-End Statements" },
  { id: "STATEMENT_ON_DEMAND", label: "Customer Statements" },
];

export default function EmailLogsPage() {
  const { auth } = useAuth();
  const { setSuccess, setError } = useToast();
  const [logs, setLogs] = useState([]);
  const [loading, setLoading] = useState(true);
  const [triggering, setTriggering] = useState(false);
  const [filterType, setFilterType] = useState("ALL");

  const loadLogs = useCallback(async () => {
    if (!auth) return;
    setLoading(true);
    try {
      const data = await getEmailLogs(null, auth);
      setLogs(Array.isArray(data) ? data : []);
    } catch (err) {
      setError(err.message || "Failed to load email delivery logs");
    } finally {
      setLoading(false);
    }
  }, [auth, setError]);

  useEffect(() => {
    loadLogs();
  }, [loadLogs]);

  const handleTriggerMonthEnd = async () => {
    setTriggering(true);
    try {
      const res = await triggerMonthEndStatements("", auth);
      setSuccess(
        `Month-end batch queued (${res?.statementsQueued ?? 0} statement PDFs for ${res?.month || "current month"}).`
      );
      setTimeout(() => {
        loadLogs();
      }, 1200);
    } catch (err) {
      setError(err.message || "Only ADMIN users can trigger month-end statement batches");
    } finally {
      setTriggering(false);
    }
  };

  const filtered = filterType === "ALL" ? logs : logs.filter((l) => l.emailType === filterType);

  return (
    <div className="space-y-6">
      <div className="page-header" style={{ display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: "12px" }}>
        <div className="page-header-title-group">
          <div className="page-header-icon-box">
            <Mail size={22} />
          </div>
          <div>
            <h1 className="page-title">Email Delivery Audit Log</h1>
            <p className="page-subtitle">
              Real-time SMTP dispatch history from Notification Service (`email_log`) with masked PII
            </p>
          </div>
        </div>

        <div style={{ display: "flex", gap: "10px", alignItems: "center", flexWrap: "wrap" }}>
          {auth?.role === "ADMIN" && (
            <button
              type="button"
              className="primary-button"
              onClick={handleTriggerMonthEnd}
              disabled={triggering}
              style={{ fontSize: "12px", padding: "8px 14px" }}
            >
              <CalendarClock size={15} />
              {triggering ? "Dispatching Month-End..." : "Trigger Month-End Demo"}
            </button>
          )}
          <button
            type="button"
            className="secondary-button"
            onClick={loadLogs}
            disabled={loading}
            style={{ fontSize: "12px", padding: "8px 14px" }}
          >
            <RefreshCw size={15} className={loading ? "animate-spin" : ""} />
            Refresh Logs
          </button>
        </div>
      </div>

      <Card>
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", flexWrap: "wrap", gap: "12px", marginBottom: "16px" }}>
          <div className="kyc-filter-tabs" style={{ display: "flex", gap: "8px", flexWrap: "wrap" }}>
            {TYPE_FILTERS.map((t) => (
              <button
                key={t.id}
                type="button"
                onClick={() => setFilterType(t.id)}
                className={`kyc-filter-tab-btn ${filterType === t.id ? "active" : ""}`}
              >
                {t.label}
              </button>
            ))}
          </div>
          <span className="text-xs opacity-70">{filtered.length} email record(s)</span>
        </div>

        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>Time</th>
                <th>Type</th>
                <th>Recipient</th>
                <th>Subject</th>
                <th>Account</th>
                <th>Reference</th>
                <th>Attachment</th>
                <th>Status</th>
                <th>Provider / Notes</th>
              </tr>
            </thead>
            <tbody>
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={9} style={{ textAlign: "center", padding: "24px" }}>
                    {loading ? "Loading email logs..." : "No email dispatch logs recorded yet."}
                  </td>
                </tr>
              ) : (
                filtered.map((entry) => (
                  <tr key={entry.id}>
                    <td style={{ whiteSpace: "nowrap", fontSize: "12px" }}>
                      {entry.sentAt || entry.createdAt
                        ? new Date(entry.sentAt || entry.createdAt).toLocaleString("en-IN")
                        : "—"}
                    </td>
                    <td>
                      <span className="status-badge">{entry.emailType}</span>
                    </td>
                    <td className="font-mono text-xs">{entry.recipientEmail}</td>
                    <td style={{ maxWidth: "240px", whiteSpace: "normal", fontSize: "12px" }}>
                      {entry.subject}
                    </td>
                    <td className="font-mono text-xs">{entry.maskedAccount || "—"}</td>
                    <td className="font-mono text-xs">{entry.referenceId || "—"}</td>
                    <td>
                      {entry.hasAttachment ? (
                        <span className="inline-flex items-center gap-1 text-xs" title={entry.attachmentName || "PDF"}>
                          <Paperclip size={13} /> PDF
                        </span>
                      ) : (
                        "—"
                      )}
                    </td>
                    <td>
                      <span
                        className={`status-badge ${
                          entry.status === "SENT"
                            ? "verified"
                            : entry.status === "FAILED"
                            ? "frozen"
                            : "pending"
                        }`}
                      >
                        {entry.status}
                      </span>
                    </td>
                    <td style={{ maxWidth: "220px", whiteSpace: "normal", fontSize: "11px" }}>
                      <div>{entry.provider}</div>
                      {entry.errorMessage && (
                        <div className="text-rose-400" style={{ marginTop: "2px" }}>
                          {entry.errorMessage}
                        </div>
                      )}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </Card>
    </div>
  );
}
