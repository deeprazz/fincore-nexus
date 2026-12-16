package com.fincore.notification_service.event;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.notification_service.email.EmailDispatchService;
import com.fincore.notification_service.email.EmailTemplateService;
import com.fincore.notification_service.email.SensitiveMaskingUtil;
import com.fincore.notification_service.email.StatementPdfGenerator;
import com.fincore.notification_service.notification.NotificationChannel;
import com.fincore.notification_service.notification.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Component
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    private final NotificationService notificationService;
    private final ProcessedEventRepository processedEventRepository;
    private final ObjectMapper objectMapper;
    private final EmailTemplateService emailTemplateService;
    private final EmailDispatchService emailDispatchService;
    private final StatementPdfGenerator statementPdfGenerator;

    public NotificationEventListener(NotificationService notificationService,
                                     ProcessedEventRepository processedEventRepository,
                                     ObjectMapper objectMapper) {
        this(notificationService, processedEventRepository, objectMapper,
                new EmailTemplateService(), null, new StatementPdfGenerator());
    }

    @Autowired
    public NotificationEventListener(NotificationService notificationService,
                                     ProcessedEventRepository processedEventRepository,
                                     ObjectMapper objectMapper,
                                     EmailTemplateService emailTemplateService,
                                     EmailDispatchService emailDispatchService,
                                     StatementPdfGenerator statementPdfGenerator) {
        this.notificationService = notificationService;
        this.processedEventRepository = processedEventRepository;
        this.objectMapper = objectMapper;
        this.emailTemplateService = emailTemplateService != null ? emailTemplateService : new EmailTemplateService();
        this.emailDispatchService = emailDispatchService;
        this.statementPdfGenerator = statementPdfGenerator != null ? statementPdfGenerator : new StatementPdfGenerator();
    }

    @KafkaListener(topics = "payment.completed", groupId = "notification-service")
    public void onPaymentCompleted(String payload) {
        handleEvent("payment.completed", payload, (node, customerId) -> {
            String utr = node.path("utr").asText("UTR");
            String amount = node.path("amount").asText("0.00");
            String content = "FinCore Alert: Your payment of INR " + amount + " (UTR: " + utr + ") has been completed successfully.";
            notificationService.sendNotification(customerId, NotificationChannel.SMS, "+91-9876543210", "Payment Successful", content, "PAYMENT_COMPLETED");
            notificationService.sendNotification(customerId, NotificationChannel.EMAIL, "customer@fincore.bank", "Payment Receipt: " + utr, content, "PAYMENT_COMPLETED");
        });
    }

    @KafkaListener(topics = "payment.failed", groupId = "notification-service")
    public void onPaymentFailed(String payload) {
        handleEvent("payment.failed", payload, (node, customerId) -> {
            String utr = node.path("utr").asText("UTR");
            String reason = node.path("reason").asText("Processing failure");
            String content = "FinCore Alert: Payment " + utr + " failed. Reason: " + reason;
            notificationService.sendNotification(customerId, NotificationChannel.SMS, "+91-9876543210", "Payment Failed", content, "PAYMENT_FAILED");
        });
    }

    @KafkaListener(topics = "loan.disbursed", groupId = "notification-service")
    public void onLoanDisbursed(String payload) {
        handleEvent("loan.disbursed", payload, (node, customerId) -> {
            String amount = node.path("disbursedAmount").asText("0.00");
            String content = "FinCore Alert: Loan amount INR " + amount + " has been disbursed to your account.";
            notificationService.sendNotification(customerId, NotificationChannel.SMS, "+91-9876543210", "Loan Disbursed", content, "LOAN_DISBURSED");
        });
    }

    @KafkaListener(topics = "kyc.approved", groupId = "notification-service")
    public void onKycApproved(String payload) {
        handleEvent("kyc.approved", payload, (node, customerId) -> {
            String fullName = node.path("fullName").asText("Customer");
            String content = "FinCore Alert: KYC verification for " + fullName + " has been APPROVED. Account opening is now unlocked.";
            notificationService.sendNotification(customerId, NotificationChannel.SMS, "+91-9876543210", "KYC Approved", content, "KYC_APPROVED");
            notificationService.sendNotification(customerId, NotificationChannel.EMAIL, "customer@fincore.bank", "KYC Verification Success", content, "KYC_APPROVED");
        });
    }

    @KafkaListener(topics = "kyc.rejected", groupId = "notification-service")
    public void onKycRejected(String payload) {
        handleEvent("kyc.rejected", payload, (node, customerId) -> {
            String reason = node.path("reason").asText("Documentation criteria not met");
            String content = "FinCore Alert: Your KYC application was rejected. Reason: " + reason;
            notificationService.sendNotification(customerId, NotificationChannel.SMS, "+91-9876543210", "KYC Rejected", content, "KYC_REJECTED");
        });
    }

    @KafkaListener(topics = "customer.logged_in", groupId = "notification-service")
    public void onCustomerLoggedIn(String payload) {
        handleEvent("customer.logged_in", payload, "eventId", (node, customerId, idKey) -> {
            String email = textOrNull(node, "email");
            String customerName = node.path("customerName").asText("Customer");
            String channel = node.path("loginChannel").asText("WEB_PORTAL");
            String maskedIp = SensitiveMaskingUtil.maskIpAddress(node.path("ipAddress").asText("unknown"));
            String userAgent = node.path("userAgent").asText("FinCore Web Portal");
            Instant loggedInAt = parseInstant(node.path("loggedInAt"), Instant.now());

            var rendered = emailTemplateService.renderLoginAlert(customerName, loggedInAt, channel, maskedIp, userAgent);
            String maskedRecipient = SensitiveMaskingUtil.maskEmail(email);

            notificationService.sendNotification(
                    customerId,
                    NotificationChannel.EMAIL,
                    maskedRecipient,
                    rendered.subject(),
                    "Customer login detected at " + loggedInAt + " via " + channel,
                    "CUSTOMER_LOGIN_ALERT"
            );

            dispatchEmail(new EmailDispatchService.EmailDispatchRequest(
                    customerId,
                    email,
                    "LOGIN_ALERT",
                    rendered.subject(),
                    rendered.htmlBody(),
                    null,
                    null,
                    null,
                    null,
                    null,
                    idKey
            ));
        });
    }

    @KafkaListener(topics = "customer.login_otp.requested", groupId = "notification-service")
    public void onCustomerLoginOtpRequested(String payload) {
        handleEvent("customer.login_otp.requested", payload, "eventId", (node, customerId, idKey) -> {
            String email = textOrNull(node, "email");
            String customerName = node.path("customerName").asText("Customer");
            String otpCode = textOrNull(node, "otpCode");
            if (otpCode == null || otpCode.isBlank()) {
                log.warn("Skipping login OTP email without code for challenge {}", textOrNull(node, "challengeId"));
                return;
            }
            int expiresInSeconds = node.path("expiresInSeconds").asInt(300);
            String challengeId = node.path("challengeId").asText("OTP");
            String maskedIp = SensitiveMaskingUtil.maskIpAddress(node.path("ipAddress").asText("unknown"));
            String userAgent = node.path("userAgent").asText("FinCore Web Portal");

            var rendered = emailTemplateService.renderLoginOtp(customerName, otpCode, expiresInSeconds, maskedIp, userAgent);
            String maskedRecipient = SensitiveMaskingUtil.maskEmail(email);

            notificationService.sendNotification(
                    customerId,
                    NotificationChannel.EMAIL,
                    maskedRecipient,
                    rendered.subject(),
                    "One-time login verification code dispatched for challenge " + SensitiveMaskingUtil.maskReference(challengeId),
                    "CUSTOMER_LOGIN_OTP"
            );

            dispatchEmail(new EmailDispatchService.EmailDispatchRequest(
                    customerId,
                    email,
                    "LOGIN_OTP",
                    rendered.subject(),
                    rendered.htmlBody(),
                    null,
                    SensitiveMaskingUtil.maskReference(challengeId),
                    null,
                    null,
                    null,
                    idKey
            ));
        });
    }

    @KafkaListener(topics = "transaction.completed", groupId = "notification-service")
    public void onTransactionCompleted(String payload) {
        handleEvent("transaction.completed", payload, "transactionId", (node, customerId, idKey) -> {
            String email = textOrNull(node, "customerEmail");
            String customerName = node.path("customerName").asText("Account Owner");
            String txType = node.path("transactionType").asText("TRANSACTION");
            BigDecimal amount = parseDecimal(node.path("amount"));
            BigDecimal balanceAfter = parseDecimal(node.path("balanceAfter"));
            String maskedAccount = SensitiveMaskingUtil.maskAccountNumber(
                    node.path("maskedAccountNumber").asText(node.path("accountId").asText("XXXX"))
            );
            String reference = node.path("referenceId").asText(node.path("transactionId").asText("N/A"));
            Instant occurredAt = parseInstant(node.path("occurredAt"), Instant.now());

            var rendered = emailTemplateService.renderTransactionAlert(
                    customerName, txType, amount, maskedAccount, balanceAfter, reference, occurredAt);
            String maskedRecipient = SensitiveMaskingUtil.maskEmail(email);

            notificationService.sendNotification(
                    customerId,
                    NotificationChannel.EMAIL,
                    maskedRecipient,
                    rendered.subject(),
                    txType + " of " + EmailTemplateService.formatInr(amount) + " on " + maskedAccount
                            + ". Balance after: " + EmailTemplateService.formatInr(balanceAfter),
                    "TRANSACTION_ALERT"
            );

            dispatchEmail(new EmailDispatchService.EmailDispatchRequest(
                    customerId,
                    email,
                    "TRANSACTION_ALERT",
                    rendered.subject(),
                    rendered.htmlBody(),
                    maskedAccount,
                    SensitiveMaskingUtil.maskReference(reference),
                    null,
                    null,
                    null,
                    idKey
            ));
        });
    }

    @KafkaListener(topics = "statement.email.requested", groupId = "notification-service")
    public void onStatementEmailRequested(String payload) {
        handleEvent("statement.email.requested", payload, "eventId", (node, customerId, idKey) -> {
            String email = textOrNull(node, "customerEmail");
            String customerName = node.path("customerName").asText("Customer");
            String source = node.path("source").asText("CUSTOMER_PORTAL");
            boolean isMonthEnd = source.startsWith("MONTH_END");
            String maskedAccount = SensitiveMaskingUtil.maskAccountNumber(
                    node.path("maskedAccountNumber").asText(node.path("accountId").asText("XXXX"))
            );
            LocalDate fromDate = parseLocalDate(node.path("fromDate"));
            LocalDate toDate = parseLocalDate(node.path("toDate"));
            BigDecimal openingBalance = parseDecimal(node.path("openingBalance"));
            BigDecimal totalDeposits = parseDecimal(node.path("totalDeposits"));
            BigDecimal totalWithdrawals = parseDecimal(node.path("totalWithdrawals"));
            BigDecimal closingBalance = parseDecimal(node.path("closingBalance"));
            int totalTx = node.path("totalTransactions").asInt(0);

            List<StatementPdfGenerator.StatementLine> lines = new ArrayList<>();
            JsonNode txArray = node.path("transactions");
            if (txArray.isArray()) {
                for (JsonNode item : txArray) {
                    lines.add(new StatementPdfGenerator.StatementLine(
                            textOrNull(item, "transactionId"),
                            textOrNull(item, "transactionType"),
                            parseDecimal(item.path("amount")),
                            parseDecimal(item.path("balanceAfter")),
                            textOrNull(item, "referenceId"),
                            parseInstant(item.path("createdAt"), null)
                    ));
                }
            }

            byte[] pdfBytes = statementPdfGenerator.generatePdf(
                    customerName,
                    maskedAccount,
                    fromDate,
                    toDate,
                    openingBalance,
                    totalDeposits,
                    totalWithdrawals,
                    closingBalance,
                    lines
            );

            String emailType = isMonthEnd ? "MONTH_END_STATEMENT" : "STATEMENT_ON_DEMAND";
            String attachmentName = "fincore-statement-" + maskedAccount.replaceAll("[^A-Za-z0-9-]", "") + ".pdf";
            var rendered = emailTemplateService.renderStatementEmail(
                    customerName,
                    maskedAccount,
                    fromDate,
                    toDate,
                    openingBalance,
                    totalDeposits,
                    totalWithdrawals,
                    closingBalance,
                    totalTx > 0 ? totalTx : lines.size(),
                    isMonthEnd
            );

            notificationService.sendNotification(
                    customerId,
                    NotificationChannel.EMAIL,
                    SensitiveMaskingUtil.maskEmail(email),
                    rendered.subject(),
                    "Statement PDF dispatched for account " + maskedAccount,
                    emailType
            );

            dispatchEmail(new EmailDispatchService.EmailDispatchRequest(
                    customerId,
                    email,
                    emailType,
                    rendered.subject(),
                    rendered.htmlBody(),
                    maskedAccount,
                    fromDate != null && toDate != null ? (fromDate + ".." + toDate) : source,
                    pdfBytes,
                    attachmentName,
                    "application/pdf",
                    idKey
            ));
        });
    }

    private void dispatchEmail(EmailDispatchService.EmailDispatchRequest request) {
        if (emailDispatchService == null) {
            return;
        }
        try {
            emailDispatchService.sendEmailAsync(request);
        } catch (Exception ex) {
            log.warn("Async email scheduling failed cleanly without affecting listener: {}", ex.getMessage());
        }
    }

    private void handleEvent(String topic, String payload, SimpleNotificationHandler handler) {
        handleEvent(topic, payload, null, (node, customerId, idKey) -> handler.handle(node, customerId));
    }

    private void handleEvent(String topic, String payload, String preferredKeyField, KeyedNotificationHandler handler) {
        try {
            JsonNode node = objectMapper.readTree(payload);
            if (node != null && node.isTextual()) {
                node = objectMapper.readTree(node.asText());
            }
            if (node == null || node.isMissingNode() || node.isNull()) {
                log.warn("Skipping empty event payload on topic {}", topic);
                return;
            }

            String uniquePart = resolveIdempotencyToken(node, preferredKeyField, payload);
            String idKey = topic + ":" + uniquePart;
            if (processedEventRepository.existsByIdempotencyKey(idKey)) {
                log.info("Already processed notification for key {}", idKey);
                return;
            }

            UUID customerId = null;
            if (node.hasNonNull("customerId")) {
                try {
                    customerId = UUID.fromString(node.get("customerId").asText());
                } catch (Exception ignored) {}
            }

            ProcessedEvent pe = new ProcessedEvent();
            pe.setIdempotencyKey(idKey);
            try {
                processedEventRepository.save(pe);
            } catch (DataIntegrityViolationException duplicate) {
                log.info("Duplicate concurrent Kafka delivery suppressed for key {}", idKey);
                return;
            }

            handler.handle(node, customerId, idKey);
        } catch (Exception e) {
            log.error("Failed to process event on topic {}: {}", topic, e.getMessage(), e);
        }
    }

    private String resolveIdempotencyToken(JsonNode node, String preferredKeyField, String rawPayload) {
        if (preferredKeyField != null && node.hasNonNull(preferredKeyField)) {
            String val = node.get(preferredKeyField).asText("").trim();
            if (!val.isBlank()) return val;
        }
        for (String candidate : new String[]{"eventId", "correlationId", "utr", "transactionId"}) {
            if (node.hasNonNull(candidate)) {
                String val = node.get(candidate).asText("").trim();
                if (!val.isBlank()) return val;
            }
        }
        return sha256Hex(rawPayload);
    }

    private String sha256Hex(String input) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest((input != null ? input : "").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash).substring(0, 32);
        } catch (Exception e) {
            return UUID.randomUUID().toString();
        }
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return null;
        String val = node.get(field).asText();
        return val != null && !val.isBlank() ? val.trim() : null;
    }

    private BigDecimal parseDecimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return BigDecimal.ZERO;
        try {
            return new BigDecimal(node.asText("0"));
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }

    private Instant parseInstant(JsonNode node, Instant fallback) {
        if (node == null || node.isMissingNode() || node.isNull()) return fallback;
        try {
            if (node.isNumber()) {
                double epochSec = node.asDouble();
                long sec = (long) epochSec;
                long nanos = Math.round((epochSec - sec) * 1_000_000_000L);
                return Instant.ofEpochSecond(sec, nanos);
            }
            return Instant.parse(node.asText().trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private LocalDate parseLocalDate(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) return null;
        try {
            if (node.isArray() && node.size() >= 3) {
                return LocalDate.of(node.get(0).asInt(), node.get(1).asInt(), node.get(2).asInt());
            }
            String txt = node.asText("").trim();
            return txt.isBlank() ? null : LocalDate.parse(txt.substring(0, Math.min(10, txt.length())));
        } catch (Exception e) {
            return null;
        }
    }

    @FunctionalInterface
    interface SimpleNotificationHandler {
        void handle(JsonNode node, UUID customerId) throws Exception;
    }

    @FunctionalInterface
    interface KeyedNotificationHandler {
        void handle(JsonNode node, UUID customerId, String idKey) throws Exception;
    }
}
