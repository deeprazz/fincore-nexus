package com.fincore.core_banking_services.transaction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.core_banking_services.account.Account;
import com.fincore.core_banking_services.account.AccountRepository;
import com.fincore.core_banking_services.account.AccountStatus;
import com.fincore.core_banking_services.customer.Customer;
import com.fincore.core_banking_services.customer.KycStatus;
import com.fincore.core_banking_services.events.OutboxEvent;
import com.fincore.core_banking_services.events.OutboxEventRepository;
import com.fincore.core_banking_services.events.StatementEmailRequestedEvent;
import com.fincore.core_banking_services.events.TransactionCompletedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Service
public class StatementEmailService {

    private static final Logger log = LoggerFactory.getLogger(StatementEmailService.class);

    private final AccountRepository accountRepository;
    private final StatementService statementService;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;

    public StatementEmailService(
            AccountRepository accountRepository,
            StatementService statementService,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper
    ) {
        this.accountRepository = accountRepository;
        this.statementService = statementService;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public StatementEmailDispatchResult queueCustomerStatementEmail(
            Customer customer,
            UUID accountId,
            LocalDate from,
            LocalDate to
    ) {
        Account account = resolveCustomerAccount(customer, accountId);
        AccountStatementResponse statement = statementService.computeStatement(account, from, to);

        UUID eventId = UUID.randomUUID();
        StatementEmailRequestedEvent event = buildEvent(
                eventId, "CUSTOMER_PORTAL", customer, account, from, to, statement);
        writeToOutbox(account.getId(), event);

        return new StatementEmailDispatchResult(
                "Statement PDF email queued for delivery.",
                maskEmail(customer.getEmail()),
                TransactionCompletedEvent.maskAccountNumber(account.getAccountNumber()),
                from,
                to,
                statement.totalTransactions()
        );
    }

    @Transactional
    public MonthEndBatchResult dispatchMonthEndStatements(
            YearMonth targetMonth,
            String source,
            boolean deterministicEventId,
            String triggeredBy
    ) {
        YearMonth month = targetMonth != null ? targetMonth : YearMonth.now();
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        List<Account> allAccounts = accountRepository.findAll();
        int queued = 0;

        for (Account account : allAccounts) {
            Customer customer = account.getCustomer();
            if (customer == null
                    || customer.getKycStatus() != KycStatus.VERIFIED
                    || customer.getEmail() == null
                    || customer.getEmail().isBlank()
                    || account.getStatus() == AccountStatus.CLOSED) {
                continue;
            }

            try {
                AccountStatementResponse statement = statementService.computeStatement(account, from, to);
                UUID eventId = deterministicEventId
                        ? UUID.nameUUIDFromBytes((account.getId() + ":" + month).getBytes(StandardCharsets.UTF_8))
                        : UUID.randomUUID();
                StatementEmailRequestedEvent event = buildEvent(
                        eventId, source, customer, account, from, to, statement);
                writeToOutbox(account.getId(), event);
                queued++;
            } catch (Exception ex) {
                log.warn("Failed to queue month-end statement for account {}: {}", account.getId(), ex.getMessage());
            }
        }

        log.info("Month-end statement batch [{}] by {}: processed={} accounts, queued={} email events",
                month, triggeredBy, allAccounts.size(), queued);
        return new MonthEndBatchResult(month.toString(), from, to, allAccounts.size(), queued, source, triggeredBy);
    }

    private Account resolveCustomerAccount(Customer customer, UUID accountId) {
        if (accountId != null) {
            Account account = accountRepository.findById(accountId)
                    .orElseThrow(() -> new IllegalArgumentException("Account not found"));
            if (!account.getCustomer().getId().equals(customer.getId())) {
                throw new SecurityException("You can only email statements for your own account");
            }
            return account;
        }
        List<Account> ownAccounts = accountRepository.findByCustomer_Id(customer.getId());
        if (ownAccounts.isEmpty()) {
            throw new IllegalArgumentException("No accounts found for customer");
        }
        return ownAccounts.get(0);
    }

    private StatementEmailRequestedEvent buildEvent(
            UUID eventId,
            String source,
            Customer customer,
            Account account,
            LocalDate from,
            LocalDate to,
            AccountStatementResponse statement
    ) {
        List<StatementEmailRequestedEvent.StatementLineItem> items = statement.transactions() == null
                ? List.of()
                : statement.transactions().stream()
                    .map(tx -> new StatementEmailRequestedEvent.StatementLineItem(
                            tx.getId(),
                            tx.getTransactionType(),
                            tx.getAmount(),
                            tx.getBalanceAfter(),
                            tx.getReferenceId(),
                            tx.getCreatedAt()
                    ))
                    .toList();

        return new StatementEmailRequestedEvent(
                eventId,
                source,
                customer.getId(),
                customer.getName(),
                customer.getEmail(),
                account.getId(),
                TransactionCompletedEvent.maskAccountNumber(account.getAccountNumber()),
                from,
                to,
                statement.openingBalance(),
                statement.totalDeposits(),
                statement.totalWithdrawals(),
                statement.closingBalance(),
                statement.totalTransactions(),
                items,
                Instant.now()
        );
    }

    private void writeToOutbox(UUID accountId, StatementEmailRequestedEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            outboxEventRepository.save(new OutboxEvent(
                    "STATEMENT",
                    accountId.toString(),
                    "statement.email.requested",
                    json
            ));
        } catch (Exception e) {
            throw new IllegalStateException("Failed to enqueue statement email event", e);
        }
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return "unknown";
        int at = email.indexOf('@');
        if (at <= 0) return "***";
        String local = email.substring(0, at);
        String domain = email.substring(at + 1).toLowerCase(Locale.ROOT);
        String visible = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        return visible + "***@" + domain;
    }

    public record StatementEmailDispatchResult(
            String message,
            String maskedEmail,
            String maskedAccount,
            LocalDate fromDate,
            LocalDate toDate,
            int transactionCount
    ) {}

    public record MonthEndBatchResult(
            String month,
            LocalDate fromDate,
            LocalDate toDate,
            int accountsScanned,
            int statementsQueued,
            String source,
            String triggeredBy
    ) {}
}
