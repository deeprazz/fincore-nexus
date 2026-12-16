package com.fincore.core_banking_services.events;

import java.time.Instant;
import java.util.UUID;

/** Event emitted when a customer requests a 6-digit login verification OTP via email. */
public record LoginOtpRequestedEvent(
        UUID eventId,
        UUID challengeId,
        UUID customerId,
        String customerName,
        String email,
        String otpCode,
        int expiresInSeconds,
        String ipAddress,
        String userAgent,
        Instant requestedAt
) {}
