package com.fincore.core_banking_services.transaction;

import com.fincore.core_banking_services.account.Account;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
public class StatementService {

    private final BankingTransactionRepository transactionRepository;

    public StatementService(BankingTransactionRepository transactionRepository) {
        this.transactionRepository = transactionRepository;
    }

    public AccountStatementResponse computeStatement(Account account, LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new IllegalArgumentException("'from' date must not be after 'to' date");
        }

        UUID accountId = account.getId();
        Instant start = from == null ? null : from.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant end = to == null ? null : to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);

        List<BankingTransaction> allTransactions = transactionRepository.findByAccountIdOrderByCreatedAtDesc(accountId);
        List<BankingTransaction> transactions = allTransactions.stream()
                .filter(t -> start == null || !t.getCreatedAt().isBefore(start))
                .filter(t -> end == null || t.getCreatedAt().isBefore(end))
                .toList();

        BigDecimal deposits = BigDecimal.ZERO;
        BigDecimal withdrawals = BigDecimal.ZERO;
        for (BankingTransaction t : transactions) {
            String type = t.getTransactionType();
            if ("DEPOSIT".equals(type) || "TRANSFER_IN".equals(type)) {
                deposits = deposits.add(t.getAmount());
            } else if ("WITHDRAWAL".equals(type) || "TRANSFER_OUT".equals(type)) {
                withdrawals = withdrawals.add(t.getAmount());
            }
        }

        BankingTransaction previousTransaction = allTransactions.stream()
                .filter(t -> start != null && t.getCreatedAt().isBefore(start))
                .max(Comparator.comparing(BankingTransaction::getCreatedAt))
                .orElse(null);

        BigDecimal openingBalance;
        if (previousTransaction != null) {
            openingBalance = previousTransaction.getBalanceAfter();
        } else if (!allTransactions.isEmpty()) {
            BankingTransaction earliest = allTransactions.get(allTransactions.size() - 1);
            openingBalance = earliest.getBalanceAfter();
            String type = earliest.getTransactionType();
            if ("DEPOSIT".equals(type) || "TRANSFER_IN".equals(type)) {
                openingBalance = openingBalance.subtract(earliest.getAmount());
            } else if ("WITHDRAWAL".equals(type) || "TRANSFER_OUT".equals(type)) {
                openingBalance = openingBalance.add(earliest.getAmount());
            }
        } else {
            openingBalance = account.getBalance();
        }

        BigDecimal closingBalance = transactions.isEmpty()
                ? openingBalance
                : transactions.get(0).getBalanceAfter();

        return new AccountStatementResponse(
                openingBalance,
                deposits,
                withdrawals,
                closingBalance,
                transactions.size(),
                transactions
        );
    }
}
