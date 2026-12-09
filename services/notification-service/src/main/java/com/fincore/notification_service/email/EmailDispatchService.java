package com.fincore.notification_service.email;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Asynchronous JavaMailSender dispatcher that logs every email attempt in email_log
 * without ever propagating SMTP failures back into banking or Kafka transaction flows.
 */
@Service
public class EmailDispatchService {

    private static final Logger log = LoggerFactory.getLogger(EmailDispatchService.class);

    private final JavaMailSender mailSender;
    private final EmailLogRepository emailLogRepository;
    private final String fromAddress;
    private final boolean mailEnabled;
    private final String configuredHost;
    private final int configuredPort;
    private final String configuredUsername;

    public EmailDispatchService(
            ObjectProvider<JavaMailSender> mailSenderProvider,
            EmailLogRepository emailLogRepository,
            @Value("${fincore.mail.from:no-reply@fincore-nexus.local}") String fromAddress,
            @Value("${fincore.mail.enabled:true}") boolean mailEnabled,
            @Value("${spring.mail.host:smtp.gmail.com}") String configuredHost,
            @Value("${spring.mail.port:587}") int configuredPort,
            @Value("${spring.mail.username:}") String configuredUsername
    ) {
        this.mailSender = mailSenderProvider.getIfAvailable();
        this.emailLogRepository = emailLogRepository;
        this.fromAddress = fromAddress;
        this.mailEnabled = mailEnabled;
        this.configuredHost = configuredHost;
        this.configuredPort = configuredPort;
        this.configuredUsername = configuredUsername;
    }

    @Async("emailTaskExecutor")
    public CompletableFuture<EmailLog> sendEmailAsync(EmailDispatchRequest request) {
        EmailLog saved = dispatchSynchronously(request);
        return CompletableFuture.completedFuture(saved);
    }

    public EmailLog dispatchSynchronously(EmailDispatchRequest request) {
        EmailLog entry = new EmailLog();
        entry.setCustomerId(request.customerId());
        entry.setRecipientEmail(SensitiveMaskingUtil.maskEmail(request.recipientEmail()));
        entry.setEmailType(request.emailType());
        entry.setSubject(request.subject());
        entry.setMaskedAccount(request.maskedAccount() != null
                ? SensitiveMaskingUtil.maskAccountNumber(request.maskedAccount())
                : null);
        entry.setReferenceId(request.referenceId());
        entry.setHasAttachment(request.attachmentBytes() != null && request.attachmentBytes().length > 0);
        entry.setAttachmentName(request.attachmentName());
        entry.setIdempotencyKey(request.idempotencyKey());
        entry.setProvider(resolveProviderLabel());

        if (request.recipientEmail() == null || request.recipientEmail().isBlank()) {
            entry.setStatus("SKIPPED");
            entry.setErrorMessage("No recipient email address registered for customer");
            return safeSave(entry);
        }

        if (!mailEnabled || mailSender == null) {
            entry.setStatus("SKIPPED");
            entry.setErrorMessage("Email sending is disabled in current environment");
            return safeSave(entry);
        }

        if ("smtp.gmail.com".equalsIgnoreCase(configuredHost)
                && (configuredUsername == null || configuredUsername.isBlank())) {
            entry.setStatus("FAILED");
            entry.setErrorMessage("Gmail SMTP credentials not configured (set MAIL_USERNAME & MAIL_PASSWORD, or set MAIL_HOST=localhost MAIL_PORT=1025 for Mailpit)");
            log.warn("Email [{}] to {} skipped/failed: Gmail SMTP credentials not configured",
                    request.emailType(), entry.getRecipientEmail());
            return safeSave(entry);
        }

        try {
            if (mailSender instanceof JavaMailSenderImpl impl) {
                if (configuredPort == 1025 && (configuredUsername == null || configuredUsername.isBlank())) {
                    impl.getJavaMailProperties().setProperty("mail.smtp.auth", "false");
                    impl.getJavaMailProperties().setProperty("mail.smtp.starttls.enable", "false");
                    impl.getJavaMailProperties().setProperty("mail.smtp.starttls.required", "false");
                } else if (configuredPort == 587 && configuredUsername != null && !configuredUsername.isBlank()) {
                    impl.getJavaMailProperties().setProperty("mail.smtp.auth", "true");
                    impl.getJavaMailProperties().setProperty("mail.smtp.starttls.enable", "true");
                }
            }

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            boolean multipart = request.attachmentBytes() != null && request.attachmentBytes().length > 0;
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, multipart, StandardCharsets.UTF_8.name());
            helper.setFrom(resolveEffectiveFrom());
            helper.setTo(request.recipientEmail().trim());
            helper.setSubject(request.subject());
            helper.setText(request.htmlBody(), true);

            if (multipart) {
                String filename = request.attachmentName() != null ? request.attachmentName() : "statement.pdf";
                String contentType = request.attachmentContentType() != null ? request.attachmentContentType() : "application/pdf";
                helper.addAttachment(filename, new ByteArrayResource(request.attachmentBytes()), contentType);
            }

            mailSender.send(mimeMessage);
            entry.setStatus("SENT");
            entry.setSentAt(OffsetDateTime.now());
            log.info("Email [{}] sent to {} via {}", request.emailType(), entry.getRecipientEmail(), entry.getProvider());
        } catch (Throwable ex) {
            entry.setStatus("FAILED");
            entry.setErrorMessage(SensitiveMaskingUtil.sanitizeError(ex));
            log.error("Failed to send [{}] email to {}: {}", request.emailType(), entry.getRecipientEmail(), entry.getErrorMessage());
        }

        return safeSave(entry);
    }

    public List<EmailLogResponse> getEmailLogs(UUID customerId) {
        List<EmailLog> logs = customerId != null
                ? emailLogRepository.findByCustomerIdOrderByCreatedAtDesc(customerId)
                : emailLogRepository.findTop100ByOrderByCreatedAtDesc();
        return logs.stream().map(EmailLogResponse::from).toList();
    }

    private EmailLog safeSave(EmailLog entry) {
        try {
            return emailLogRepository.save(entry);
        } catch (Exception ex) {
            log.error("Unable to persist email_log row for {}: {}", entry.getEmailType(), ex.getMessage());
            return entry;
        }
    }

    private String resolveProviderLabel() {
        if (configuredPort == 1025 || "mailpit".equalsIgnoreCase(configuredHost)) {
            return "mailpit-smtp";
        }
        return configuredHost != null && !configuredHost.isBlank() ? configuredHost : "smtp";
    }

    private String resolveEffectiveFrom() {
        if (fromAddress != null && !fromAddress.isBlank()) {
            return fromAddress.trim();
        }
        if (configuredUsername != null && configuredUsername.contains("@")) {
            return configuredUsername.trim();
        }
        return "no-reply@fincore-nexus.local";
    }

    public record EmailDispatchRequest(
            UUID customerId,
            String recipientEmail,
            String emailType,
            String subject,
            String htmlBody,
            String maskedAccount,
            String referenceId,
            byte[] attachmentBytes,
            String attachmentName,
            String attachmentContentType,
            String idempotencyKey
    ) {}
}
