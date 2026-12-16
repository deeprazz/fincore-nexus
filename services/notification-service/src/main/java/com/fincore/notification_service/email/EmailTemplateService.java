package com.fincore.notification_service.email;

import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Generates FinCore Nexus branded HTML email bodies for security alerts, ledger transactions, and PDF statements.
 */
@Service
public class EmailTemplateService {

    private static final ZoneId DISPLAY_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm:ss a z").withZone(DISPLAY_ZONE);
    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("MMMM yyyy");

    public RenderedEmail renderLoginAlert(
            String customerName,
            Instant loginTime,
            String loginChannel,
            String maskedIp,
            String userAgent
    ) {
        String name = safeName(customerName);
        String subject = "FinCore Nexus Security Alert: New Customer Portal Login";
        String timestamp = TS_FMT.format(loginTime != null ? loginTime : Instant.now());
        String channel = loginChannel != null && !loginChannel.isBlank() ? loginChannel : "WEB_PORTAL";
        String ip = maskedIp != null && !maskedIp.isBlank() ? maskedIp : "unknown";
        String agent = userAgent != null && !userAgent.isBlank() ? truncate(userAgent, 96) : "FinCore Web Client";

        String body = """
                <p style="margin:0 0 14px;font-size:15px;color:#1e293b;">Dear <strong>%s</strong>,</p>
                <p style="margin:0 0 18px;font-size:14px;line-height:1.6;color:#475569;">
                  A new login to your <strong>FinCore Nexus Digital Banking</strong> profile was detected.
                </p>
                %s
                <p style="margin:18px 0 0;font-size:13px;line-height:1.6;color:#64748b;">
                  If this was you, no action is needed. If you do not recognize this sign-in, please freeze your account or contact FinCore Support immediately.
                </p>
                """.formatted(
                esc(name),
                keyValueTable(new String[][]{
                        {"Login Time", timestamp},
                        {"Channel", channel},
                        {"Origin IP (Masked)", ip},
                        {"Device / Client", agent}
                })
        );

        return new RenderedEmail(subject, wrapLayout("Sign-In Security Alert", "#1d4ed8", body));
    }

    public RenderedEmail renderLoginOtp(
            String customerName,
            String otpCode,
            int expiresInSeconds,
            String maskedIp,
            String userAgent
    ) {
        String name = safeName(customerName);
        String subject = "FinCore Nexus Verification Code (Login OTP)";
        int ttlMinutes = Math.max(1, (expiresInSeconds + 59) / 60);
        String ip = maskedIp != null && !maskedIp.isBlank() ? maskedIp : "unknown";
        String agent = userAgent != null && !userAgent.isBlank() ? truncate(userAgent, 96) : "FinCore Web Client";
        String code = otpCode != null ? otpCode.trim() : "000000";

        String body = """
                <p style="margin:0 0 14px;font-size:15px;color:#1e293b;">Dear <strong>%s</strong>,</p>
                <p style="margin:0 0 16px;font-size:14px;line-height:1.6;color:#475569;">
                  Use the one-time verification code below to complete your sign-in to <strong>FinCore Nexus Digital Banking</strong>.
                </p>
                <div style="margin:18px 0;padding:18px;background:#eff6ff;border:1px solid #bfdbfe;border-radius:10px;text-align:center;">
                  <div style="font-size:11px;font-weight:700;letter-spacing:0.12em;text-transform:uppercase;color:#1d4ed8;margin-bottom:6px;">
                    One-Time Verification Code
                  </div>
                  <div style="font-family:Consolas,Monaco,'Courier New',monospace;font-size:32px;font-weight:800;letter-spacing:0.28em;color:#0f172a;">
                    %s
                  </div>
                  <div style="margin-top:8px;font-size:12px;color:#475569;">
                    Valid for %d minute%s · Single-use only
                  </div>
                </div>
                %s
                <p style="margin:18px 0 0;font-size:13px;line-height:1.6;color:#64748b;">
                  Never share this OTP with anyone. FinCore staff will never ask for your verification code.
                </p>
                """.formatted(
                esc(name),
                esc(code),
                ttlMinutes,
                ttlMinutes == 1 ? "" : "s",
                keyValueTable(new String[][]{
                        {"Origin IP (Masked)", ip},
                        {"Device / Client", agent}
                })
        );

        return new RenderedEmail(subject, wrapLayout("Login Verification Code", "#1d4ed8", body));
    }

    public RenderedEmail renderTransactionAlert(
            String customerName,
            String transactionType,
            BigDecimal amount,
            String maskedAccount,
            BigDecimal balanceAfter,
            String reference,
            Instant occurredAt
    ) {
        String name = safeName(customerName);
        String typeLabel = formatTransactionLabel(transactionType);
        String amountStr = formatInr(amount);
        String balanceStr = formatInr(balanceAfter);
        String accountLabel = SensitiveMaskingUtil.maskAccountNumber(maskedAccount);
        String refLabel = SensitiveMaskingUtil.maskReference(reference);
        String timeStr = TS_FMT.format(occurredAt != null ? occurredAt : Instant.now());

        boolean isCredit = "DEPOSIT".equalsIgnoreCase(transactionType) || "TRANSFER_IN".equalsIgnoreCase(transactionType);
        String accent = isCredit ? "#047857" : "#b45309";
        String subject = "FinCore Nexus Alert: " + typeLabel + " of " + amountStr + " (" + accountLabel + ")";

        String body = """
                <p style="margin:0 0 14px;font-size:15px;color:#1e293b;">Dear <strong>%s</strong>,</p>
                <p style="margin:0 0 18px;font-size:14px;line-height:1.6;color:#475569;">
                  Your FinCore Nexus account <strong>%s</strong> was updated with the following <strong>%s</strong> transaction:
                </p>
                %s
                <p style="margin:18px 0 0;font-size:13px;line-height:1.6;color:#64748b;">
                  Keep your transaction PIN confidential. Never share OTPs, passwords, or PINs with anyone.
                </p>
                """.formatted(
                esc(name),
                esc(accountLabel),
                esc(typeLabel),
                keyValueTable(new String[][]{
                        {"Transaction Type", typeLabel},
                        {"Amount", amountStr},
                        {"Masked Account", accountLabel},
                        {"Balance After", balanceStr},
                        {"Reference ID", refLabel},
                        {"Transaction Time", timeStr}
                })
        );

        return new RenderedEmail(subject, wrapLayout("Account Transaction Alert", accent, body));
    }

    public RenderedEmail renderStatementEmail(
            String customerName,
            String maskedAccount,
            LocalDate fromDate,
            LocalDate toDate,
            BigDecimal openingBalance,
            BigDecimal totalDeposits,
            BigDecimal totalWithdrawals,
            BigDecimal closingBalance,
            int transactionCount,
            boolean isMonthEnd
    ) {
        String name = safeName(customerName);
        String accountLabel = SensitiveMaskingUtil.maskAccountNumber(maskedAccount);
        String periodText = formatPeriod(fromDate, toDate);
        String subject = isMonthEnd && toDate != null
                ? "FinCore Nexus Monthly Statement — " + MONTH_FMT.format(toDate) + " (" + accountLabel + ")"
                : "FinCore Nexus Account Statement (" + periodText + ")";

        String intro = isMonthEnd
                ? "Your automated month-end PDF account statement for <strong>" + esc(accountLabel) + "</strong> is attached to this email."
                : "Your requested PDF account statement for <strong>" + esc(accountLabel) + "</strong> is attached to this email.";

        String body = """
                <p style="margin:0 0 14px;font-size:15px;color:#1e293b;">Dear <strong>%s</strong>,</p>
                <p style="margin:0 0 18px;font-size:14px;line-height:1.6;color:#475569;">%s</p>
                %s
                <p style="margin:18px 0 0;font-size:13px;line-height:1.6;color:#64748b;">
                  For your privacy, account identifiers in this summary are masked. Please open the attached PDF for full itemized ledger activity.
                </p>
                """.formatted(
                esc(name),
                intro,
                keyValueTable(new String[][]{
                        {"Masked Account", accountLabel},
                        {"Statement Period", periodText},
                        {"Opening Balance", formatInr(openingBalance)},
                        {"Total Credits", formatInr(totalDeposits)},
                        {"Total Debits", formatInr(totalWithdrawals)},
                        {"Closing Balance", formatInr(closingBalance)},
                        {"Transactions Included", String.valueOf(transactionCount)}
                })
        );

        String badgeTitle = isMonthEnd ? "Month-End Account Statement" : "Account Statement Ready";
        return new RenderedEmail(subject, wrapLayout(badgeTitle, "#0f172a", body));
    }

    public static String formatInr(BigDecimal amount) {
        BigDecimal safe = amount != null ? amount : BigDecimal.ZERO;
        NumberFormat fmt = NumberFormat.getNumberInstance(Locale.forLanguageTag("en-IN"));
        fmt.setMinimumFractionDigits(2);
        fmt.setMaximumFractionDigits(2);
        return "INR " + fmt.format(safe);
    }

    private String formatTransactionLabel(String rawType) {
        if (rawType == null) return "Transaction";
        return switch (rawType.toUpperCase(Locale.ROOT)) {
            case "DEPOSIT" -> "Credit (Deposit)";
            case "WITHDRAWAL" -> "Debit (Withdrawal)";
            case "TRANSFER_OUT" -> "Debit (Transfer Out)";
            case "TRANSFER_IN" -> "Credit (Transfer In)";
            default -> rawType.replace('_', ' ');
        };
    }

    private String formatPeriod(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null) {
            return fromDate + " to " + toDate;
        }
        if (fromDate != null) {
            return "From " + fromDate;
        }
        if (toDate != null) {
            return "Up to " + toDate;
        }
        return "Complete Available History";
    }

    private String keyValueTable(String[][] rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("<table role=\"presentation\" style=\"width:100%;border-collapse:collapse;background:#f8fafc;border:1px solid #e2e8f0;border-radius:8px;overflow:hidden;\">");
        for (String[] row : rows) {
            sb.append("<tr>")
              .append("<td style=\"padding:10px 14px;border-bottom:1px solid #e2e8f0;font-size:12px;font-weight:600;color:#64748b;text-transform:uppercase;letter-spacing:0.04em;width:42%;\">")
              .append(esc(row[0]))
              .append("</td>")
              .append("<td style=\"padding:10px 14px;border-bottom:1px solid #e2e8f0;font-size:13px;font-weight:600;color:#0f172a;font-family:'Segoe UI',Arial,sans-serif;\">")
              .append(esc(row[1]))
              .append("</td>")
              .append("</tr>");
        }
        sb.append("</table>");
        return sb.toString();
    }

    private String wrapLayout(String headerSubtitle, String accentHex, String bodyHtml) {
        return """
                <!DOCTYPE html>
                <html lang="en">
                <body style="margin:0;padding:24px;background:#f1f5f9;font-family:'Segoe UI',Arial,sans-serif;">
                  <table role="presentation" style="max-width:600px;margin:0 auto;width:100%%;background:#ffffff;border-radius:12px;overflow:hidden;border:1px solid #cbd5e1;">
                    <tr>
                      <td style="background:#0f172a;padding:22px 28px;border-bottom:4px solid %s;">
                        <div style="font-size:20px;font-weight:700;color:#ffffff;letter-spacing:-0.02em;">FinCore Nexus</div>
                        <div style="font-size:12px;font-weight:600;color:#93c5fd;margin-top:4px;text-transform:uppercase;letter-spacing:0.08em;">%s</div>
                      </td>
                    </tr>
                    <tr>
                      <td style="padding:26px 28px;">
                        %s
                      </td>
                    </tr>
                    <tr>
                      <td style="padding:16px 28px;background:#f8fafc;border-top:1px solid #e2e8f0;font-size:11px;color:#64748b;line-height:1.5;">
                        This is an automated security &amp; ledger notification from <strong>FinCore Nexus Digital Banking</strong>. Please do not reply to this message.
                      </td>
                    </tr>
                  </table>
                </body>
                </html>
                """.formatted(accentHex, esc(headerSubtitle), bodyHtml);
    }

    private String safeName(String name) {
        return (name == null || name.isBlank()) ? "Valued Customer" : name.trim();
    }

    private String truncate(String val, int maxLen) {
        return val.length() <= maxLen ? val : val.substring(0, maxLen) + "...";
    }

    private String esc(String val) {
        return HtmlUtils.htmlEscape(val != null ? val : "");
    }

    public record RenderedEmail(String subject, String htmlBody) {}
}
