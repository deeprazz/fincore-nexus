package com.fincore.core_banking_services.customer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.core_banking_services.events.LoginOtpRequestedEvent;
import com.fincore.core_banking_services.events.OutboxEvent;
import com.fincore.core_banking_services.events.OutboxEventRepository;
import com.fincore.core_banking_services.transaction.StatementEmailService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

/**
 * Generates and verifies single-use 6-digit login OTP challenges stored hashed at rest.
 */
@Service
public class LoginOtpService {

    public static final int OTP_TTL_SECONDS = 300;
    public static final int MAX_ATTEMPTS = 5;

    private final LoginOtpRepository otpRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final SecureRandom secureRandom = new SecureRandom();

    public LoginOtpService(
            LoginOtpRepository otpRepository,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper
    ) {
        this.otpRepository = otpRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public OtpChallengeResult requestLoginOtp(Customer customer, String ipAddress, String userAgent) {
        if (customer == null || customer.getEmail() == null || customer.getEmail().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Customer does not have a registered email address");
        }

        // Invalidate any previous active OTPs for this customer
        Instant now = Instant.now();
        List<LoginOtp> open = otpRepository.findByCustomerIdAndUsedAtIsNull(customer.getId());
        for (LoginOtp prior : open) {
            prior.setUsedAt(now);
        }
        if (!open.isEmpty()) {
            otpRepository.saveAll(open);
        }

        UUID challengeId = UUID.randomUUID();
        String code = String.format("%06d", secureRandom.nextInt(1_000_000));
        String otpHash = hashOtp(challengeId, code);
        Instant expiresAt = now.plus(Duration.ofSeconds(OTP_TTL_SECONDS));

        otpRepository.save(new LoginOtp(challengeId, customer.getId(), otpHash, expiresAt));

        LoginOtpRequestedEvent event = new LoginOtpRequestedEvent(
                UUID.randomUUID(),
                challengeId,
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                code,
                OTP_TTL_SECONDS,
                ipAddress,
                userAgent,
                now
        );

        try {
            String payload = objectMapper.writeValueAsString(event);
            outboxEventRepository.save(new OutboxEvent(
                    "CUSTOMER",
                    customer.getId().toString(),
                    "customer.login_otp.requested",
                    payload
            ));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to enqueue login OTP email event", e);
        }

        String masked = StatementEmailService.maskEmail(customer.getEmail());
        return new OtpChallengeResult(
                challengeId,
                masked,
                OTP_TTL_SECONDS,
                "6-digit login OTP queued for delivery to " + masked
        );
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public void verifyLoginOtp(Customer customer, UUID challengeId, String submittedOtp) {
        if (customer == null || challengeId == null || submittedOtp == null || !submittedOtp.trim().matches("\\d{6}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A valid challengeId and 6-digit OTP are required");
        }

        LoginOtp otpRecord = otpRepository.findById(challengeId)
                .filter(o -> o.getCustomerId().equals(customer.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid or unknown OTP challenge"));

        Instant now = Instant.now();
        if (otpRecord.getUsedAt() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This OTP has already been used. Please request a new one.");
        }
        if (now.isAfter(otpRecord.getExpiresAt())) {
            otpRecord.setUsedAt(now);
            otpRepository.save(otpRecord);
            throw new ResponseStatusException(HttpStatus.GONE, "This OTP has expired. Please request a new code.");
        }
        if (otpRecord.getAttempts() >= MAX_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Maximum OTP attempts exceeded. Please request a new code.");
        }

        String submittedHash = hashOtp(challengeId, submittedOtp.trim());
        boolean matches = MessageDigest.isEqual(
                otpRecord.getOtpHash().getBytes(StandardCharsets.UTF_8),
                submittedHash.getBytes(StandardCharsets.UTF_8)
        );

        if (!matches) {
            otpRecord.incrementAttempts();
            otpRepository.save(otpRecord);
            int remaining = Math.max(0, MAX_ATTEMPTS - otpRecord.getAttempts());
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    remaining > 0
                            ? "Incorrect OTP code. " + remaining + " attempt(s) remaining."
                            : "Incorrect OTP code. Maximum attempts reached; request a new OTP."
            );
        }

        otpRecord.setUsedAt(now);
        otpRepository.save(otpRecord);
    }

    private String hashOtp(UUID challengeId, String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((challengeId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record OtpChallengeResult(
            UUID challengeId,
            String maskedEmail,
            int expiresInSeconds,
            String message
    ) {}
}
