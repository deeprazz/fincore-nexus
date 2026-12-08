import React from "react";
import { Shield, AlertTriangle, CheckCircle, XCircle } from "lucide-react";

export function RiskBadge({ level }) {
  const normalized = String(level || "LOW").toUpperCase();
  const config = {
    LOW: { cls: "kyc-pill kyc-pill-pass", label: "Low Risk" },
    MEDIUM: { cls: "kyc-pill kyc-pill-warn", label: "Medium Risk" },
    HIGH: { cls: "kyc-pill kyc-pill-fail", label: "High Risk" },
  };

  const c = config[normalized] || config.LOW;
  return <span className={c.cls}>{c.label}</span>;
}

export default function RiskPanel({ application }) {
  if (!application) return null;

  const {
    riskLevel = "LOW",
    riskScore = 0.05,
    pepMatch = false,
    sanctionsMatch = false,
    riskReasons = "",
  } = application;

  const scorePct = Math.round(Number(riskScore) * 100);
  const reasonsList = riskReasons
    ? riskReasons.split(";").map((r) => r.trim()).filter(Boolean)
    : ["No adverse risk indicators identified."];

  return (
    <div className="kyc-subpanel">
      <div className="kyc-subpanel-header">
        <div className="kyc-subpanel-title">
          <Shield className="w-5 h-5 text-indigo-400" />
          <h3>Risk &amp; Compliance Assessment</h3>
        </div>
        <RiskBadge level={riskLevel} />
      </div>

      <div className="kyc-risk-grid">
        <div className="kyc-inner-box">
          <p className="kyc-label-xs">Calculated Risk Score</p>
          <div className="kyc-score-line">
            <span className="kyc-score-big">{Number(riskScore).toFixed(2)}</span>
            <span className="kyc-muted-sm">({scorePct}%)</span>
          </div>
          <div className="kyc-progress-track">
            <div
              className={`kyc-progress-fill ${
                riskLevel === "HIGH"
                  ? "kyc-fill-rose"
                  : riskLevel === "MEDIUM"
                  ? "kyc-fill-amber"
                  : "kyc-fill-emerald"
              }`}
              style={{ width: `${Math.min(100, Math.max(5, scorePct))}%` }}
            />
          </div>
        </div>

        <div className="kyc-inner-box">
          <p className="kyc-label-xs">PEP Screening</p>
          <div className="kyc-liveness-row">
            {pepMatch ? (
              <>
                <AlertTriangle className="w-5 h-5 text-amber-500 shrink-0" />
                <span className="kyc-text-warn">PEP Identified</span>
              </>
            ) : (
              <>
                <CheckCircle className="w-5 h-5 text-emerald-500 shrink-0" />
                <span className="kyc-text-pass">Clean / No Match</span>
              </>
            )}
          </div>
          <p className="kyc-caption">Politically Exposed Persons registry</p>
        </div>

        <div className="kyc-inner-box">
          <p className="kyc-label-xs">Sanctions Watchlist</p>
          <div className="kyc-liveness-row">
            {sanctionsMatch ? (
              <>
                <XCircle className="w-5 h-5 text-rose-500 shrink-0" />
                <span className="kyc-text-fail">Watchlist Match</span>
              </>
            ) : (
              <>
                <CheckCircle className="w-5 h-5 text-emerald-500 shrink-0" />
                <span className="kyc-text-pass">Clear / Unrestricted</span>
              </>
            )}
          </div>
          <p className="kyc-caption">Global OFAC/UN sanctions database</p>
        </div>
      </div>

      <div className="kyc-reasons-box">
        <p className="kyc-label-xs">Evaluated Risk Factors</p>
        <ul className="kyc-reasons-list">
          {reasonsList.map((reason, idx) => (
            <li key={idx}>
              <span className="kyc-reason-dot" />
              <span>{reason}</span>
            </li>
          ))}
        </ul>
      </div>
    </div>
  );
}
