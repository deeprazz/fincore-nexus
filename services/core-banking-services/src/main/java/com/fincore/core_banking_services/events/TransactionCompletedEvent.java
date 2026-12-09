package com.fincore.core_banking_services.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Event emitted for a persisted banking transaction, after the DB transaction commits. */
public record TransactionCompletedEvent(
        UUID eventId,
        UUID transactionId,
        UUID accountId,
        String maskedAccountNumber,
        UUID customerId,
        String customerName,
        String customerEmail,
        String transactionType,
        BigDecimal amount,
        BigDecimal balanceAfter,
        UUID referenceId,
        Instant occurredAt
) {
    /** Backward-compatible constructor used by existing unit tests. */
    public TransactionCompletedEvent(
            UUID transactionId,
            UUID accountId,
            String transactionType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            UUID referenceId,
            Instant occurredAt
    ) {
        this(transactionId, transactionId, accountId, null, null, null, null,
                transactionType, amount, balanceAfter, referenceId, occurredAt);
    }

    public static String maskAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return "XXXX-XXXX";
        }
        String digits = accountNumber.trim().replaceAll("[^A-Za-z0-9]", "");
        if (digits.length() <= 4) {
            return "XXXX-" + digits;
        }
        return "XXXX-XXXX-" + digits.substring(digits.length() - 4);
    }
}
