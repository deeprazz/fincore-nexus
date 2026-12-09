package com.fincore.core_banking_services.events;

import java.time.Instant;
import java.util.UUID;

/** Event emitted whenever a customer signs in successfully via the authentication endpoint. */
public record CustomerLoggedInEvent(
        UUID eventId,
        UUID customerId,
        String customerName,
        String email,
        String loginChannel,
        String ipAddress,
        String userAgent,
        Instant loggedInAt
) {}
