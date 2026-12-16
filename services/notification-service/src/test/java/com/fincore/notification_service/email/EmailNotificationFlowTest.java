package com.fincore.notification_service.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.notification_service.event.NotificationEventListener;
import com.fincore.notification_service.event.ProcessedEvent;
import com.fincore.notification_service.event.ProcessedEventRepository;
import com.fincore.notification_service.notification.NotificationService;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmailNotificationFlowTest {

    private NotificationService notificationService;
    private ProcessedEventRepository processedEventRepository;
    private EmailDispatchService emailDispatchService;
    private EmailLogRepository emailLogRepository;
    private JavaMailSender javaMailSender;
    private NotificationEventListener listener;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationService.class);
        processedEventRepository = mock(ProcessedEventRepository.class);
        emailLogRepository = mock(EmailLogRepository.class);
        javaMailSender = mock(JavaMailSender.class);
        when(javaMailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage(Session.getInstance(new Properties())));
        when(emailLogRepository.save(any(EmailLog.class))).thenAnswer(inv -> inv.getArgument(0));

        ObjectProvider<JavaMailSender> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(javaMailSender);

        emailDispatchService = new EmailDispatchService(
                provider, emailLogRepository, "no-reply@fincore-nexus.local", true, "localhost", 1025, "");
        EmailDispatchService dispatchSpy = spy(emailDispatchService);
        doAnswer(inv -> {
            EmailLog res = dispatchSpy.dispatchSynchronously(inv.getArgument(0));
            return java.util.concurrent.CompletableFuture.completedFuture(res);
        }).when(dispatchSpy).sendEmailAsync(any());

        listener = new NotificationEventListener(
                notificationService,
                processedEventRepository,
                new ObjectMapper().findAndRegisterModules(),
                new EmailTemplateService(),
                dispatchSpy,
                new StatementPdfGenerator()
        );
    }

    @Test
    void testCustomerLoginEvent_sendsEmailAndDeduplicatesReplay() {
        String eventId = UUID.randomUUID().toString();
        String customerId = UUID.randomUUID().toString();
        String payload = """
                {
                  "eventId": "%s",
                  "customerId": "%s",
                  "customerName": "Ankit Verma",
                  "email": "ankit@gmail.com",
                  "loginChannel": "WEB_PORTAL",
                  "ipAddress": "192.168.1.55",
                  "userAgent": "Chrome",
                  "loggedInAt": "2026-12-09T12:00:00Z"
                }
                """.formatted(eventId, customerId);

        when(processedEventRepository.existsByIdempotencyKey("customer.logged_in:" + eventId))
                .thenReturn(false)
                .thenReturn(true);

        listener.onCustomerLoggedIn(payload);
        listener.onCustomerLoggedIn(payload); // Kafka replay

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
        ArgumentCaptor<EmailLog> logCap = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(1)).save(logCap.capture());
        assertEquals("LOGIN_ALERT", logCap.getValue().getEmailType());
        assertEquals("SENT", logCap.getValue().getStatus());
        assertEquals("an***@gmail.com", logCap.getValue().getRecipientEmail());
    }

    @Test
    void testTransactionCompletedEvent_sendsHtmlAlertAndDeduplicatesReplay() {
        String txId = UUID.randomUUID().toString();
        String accId = UUID.randomUUID().toString();
        String custId = UUID.randomUUID().toString();
        String payload = """
                {
                  "eventId": "%s",
                  "transactionId": "%s",
                  "accountId": "%s",
                  "maskedAccountNumber": "XXXX-XXXX-0001",
                  "customerId": "%s",
                  "customerName": "Ankit Verma",
                  "customerEmail": "ankit@gmail.com",
                  "transactionType": "TRANSFER_OUT",
                  "amount": 2500.00,
                  "balanceAfter": 17500.00,
                  "referenceId": "%s",
                  "occurredAt": "2026-12-09T12:15:00Z"
                }
                """.formatted(UUID.randomUUID(), txId, accId, custId, UUID.randomUUID());

        when(processedEventRepository.existsByIdempotencyKey("transaction.completed:" + txId))
                .thenReturn(false)
                .thenReturn(true);

        listener.onTransactionCompleted(payload);
        listener.onTransactionCompleted(payload);

        verify(javaMailSender, times(1)).send(any(MimeMessage.class));
        ArgumentCaptor<EmailLog> logCap = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(1)).save(logCap.capture());
        assertEquals("TRANSACTION_ALERT", logCap.getValue().getEmailType());
        assertEquals("XXXX-XXXX-0001", logCap.getValue().getMaskedAccount());
        assertEquals("SENT", logCap.getValue().getStatus());
    }

    @Test
    void testStatementEmailEvent_generatesPdfAndSendsAttachment() {
        String eventId = UUID.randomUUID().toString();
        String payload = """
                {
                  "eventId": "%s",
                  "source": "CUSTOMER_PORTAL",
                  "customerId": "%s",
                  "customerName": "Ankit Verma",
                  "customerEmail": "ankit@gmail.com",
                  "accountId": "%s",
                  "maskedAccountNumber": "XXXX-XXXX-0001",
                  "fromDate": "2026-12-01",
                  "toDate": "2026-12-09",
                  "openingBalance": 10000.00,
                  "totalDeposits": 5000.00,
                  "totalWithdrawals": 1500.00,
                  "closingBalance": 13500.00,
                  "totalTransactions": 1,
                  "transactions": [
                    {
                      "transactionId": "%s",
                      "transactionType": "DEPOSIT",
                      "amount": 5000.00,
                      "balanceAfter": 15000.00,
                      "referenceId": "%s",
                      "createdAt": "2026-12-05T08:00:00Z"
                    }
                  ],
                  "requestedAt": "2026-12-09T12:20:00Z"
                }
                """.formatted(eventId, UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        when(processedEventRepository.existsByIdempotencyKey("statement.email.requested:" + eventId)).thenReturn(false);

        listener.onStatementEmailRequested(payload);

        ArgumentCaptor<EmailLog> logCap = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(1)).save(logCap.capture());
        assertEquals("STATEMENT_ON_DEMAND", logCap.getValue().getEmailType());
        assertTrue(logCap.getValue().isHasAttachment());
        assertTrue(logCap.getValue().getAttachmentName().endsWith(".pdf"));
        assertEquals("SENT", logCap.getValue().getStatus());
    }

    @Test
    void testSmtpFailureNeverThrowsAndLogsFailedStatus() {
        doThrow(new MailSendException("SMTP server unreachable")).when(javaMailSender).send(any(MimeMessage.class));

        EmailLog result = emailDispatchService.dispatchSynchronously(
                new EmailDispatchService.EmailDispatchRequest(
                        UUID.randomUUID(),
                        "ankit@gmail.com",
                        "LOGIN_ALERT",
                        "Login Alert",
                        "<html><body>Hi</body></html>",
                        null,
                        null,
                        null,
                        null,
                        null,
                        "k1"
                )
        );

        assertEquals("FAILED", result.getStatus());
        assertNotNull(result.getErrorMessage());
        assertEquals("an***@gmail.com", result.getRecipientEmail());
    }

    @Test
    void testPdfGeneratorProducesValidPdfHeaderAndMasking() {
        byte[] pdf = new StatementPdfGenerator().generatePdf(
                "Ankit Verma",
                "1000-0000-0001",
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 9),
                BigDecimal.valueOf(5000),
                BigDecimal.valueOf(2000),
                BigDecimal.valueOf(500),
                BigDecimal.valueOf(6500),
                List.of(new StatementPdfGenerator.StatementLine(
                        UUID.randomUUID().toString(),
                        "DEPOSIT",
                        BigDecimal.valueOf(2000),
                        BigDecimal.valueOf(7000),
                        UUID.randomUUID().toString(),
                        Instant.now()
                ))
        );

        assertTrue(pdf.length > 500);
        assertEquals("%PDF-", new String(pdf, 0, 5, StandardCharsets.US_ASCII));
        assertEquals("XXXX-XXXX-0001", SensitiveMaskingUtil.maskAccountNumber("1000-0000-0001"));
        assertEquals("192.168.xxx.xxx", SensitiveMaskingUtil.maskIpAddress("192.168.1.44"));
    }

    @Test
    void testCustomerLoginOtpEvent_sendsOtpEmailOmittedFromSubjectAndDeduplicatesReplay() throws Exception {
        String eventId = UUID.randomUUID().toString();
        String challengeId = UUID.randomUUID().toString();
        String customerId = UUID.randomUUID().toString();
        String otpCode = "482915";
        String payload = """
                {
                  "eventId": "%s",
                  "challengeId": "%s",
                  "customerId": "%s",
                  "customerName": "Ankit Verma",
                  "email": "ankit@gmail.com",
                  "otpCode": "%s",
                  "expiresInSeconds": 300,
                  "ipAddress": "192.168.1.55",
                  "userAgent": "Chrome",
                  "requestedAt": "2026-12-15T10:00:00Z"
                }
                """.formatted(eventId, challengeId, customerId, otpCode);

        when(processedEventRepository.existsByIdempotencyKey("customer.login_otp.requested:" + eventId))
                .thenReturn(false)
                .thenReturn(true);

        listener.onCustomerLoginOtpRequested(payload);
        listener.onCustomerLoginOtpRequested(payload); // Kafka replay

        ArgumentCaptor<MimeMessage> mailCap = ArgumentCaptor.forClass(MimeMessage.class);
        verify(javaMailSender, times(1)).send(mailCap.capture());

        StringBuilder rawMail = new StringBuilder();
        try (var baos = new java.io.ByteArrayOutputStream()) {
            mailCap.getValue().writeTo(baos);
            rawMail.append(baos.toString(StandardCharsets.UTF_8));
        }
        assertTrue(rawMail.toString().contains(otpCode));

        ArgumentCaptor<EmailLog> logCap = ArgumentCaptor.forClass(EmailLog.class);
        verify(emailLogRepository, times(1)).save(logCap.capture());
        assertEquals("LOGIN_OTP", logCap.getValue().getEmailType());
        assertEquals("SENT", logCap.getValue().getStatus());
        assertEquals("an***@gmail.com", logCap.getValue().getRecipientEmail());
        assertFalse(logCap.getValue().getSubject().contains(otpCode));
    }
}
