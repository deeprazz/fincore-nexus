package com.fincore.core_banking_services.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Event emitted when a PDF account statement should be emailed to a customer. */
public record StatementEmailRequestedEvent(
        UUID eventId,
        String source,
        UUID customerId,
        String customerName,
        String customerEmail,
        UUID accountId,
        String maskedAccountNumber,
        LocalDate fromDate,
        LocalDate toDate,
        BigDecimal openingBalance,
        BigDecimal totalDeposits,
        BigDecimal totalWithdrawals,
        BigDecimal closingBalance,
        int totalTransactions,
        List<StatementLineItem> transactions,
        Instant requestedAt
) {
    public record StatementLineItem(
            UUID transactionId,
            String transactionType,
            BigDecimal amount,
            BigDecimal balanceAfter,
            UUID referenceId,
            Instant createdAt
    ) {}
}
