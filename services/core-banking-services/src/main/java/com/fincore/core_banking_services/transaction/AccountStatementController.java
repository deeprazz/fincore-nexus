
package com.fincore.core_banking_services.transaction;

import com.fincore.core_banking_services.account.Account;
import com.fincore.core_banking_services.account.AccountRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.UUID;


@RestController
@RequestMapping("/api/accounts")
public class AccountStatementController {

    private final BankingTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final StatementService statementService;

    public AccountStatementController(
            BankingTransactionRepository transactionRepository,
            AccountRepository accountRepository) {
        this(transactionRepository, accountRepository, new StatementService(transactionRepository));
    }

    @Autowired
    public AccountStatementController(
            BankingTransactionRepository transactionRepository,
            AccountRepository accountRepository,
            StatementService statementService) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.statementService = statementService;
    }

    @GetMapping(value = "/{accountId}/statement", produces = "application/json")
    public AccountStatementResponse getAccountStatement(
            @PathVariable UUID accountId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to) {

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account not found"));

        return computeStatement(account, from, to);
    }

    @GetMapping(value = {"/{accountId}/statement", "/{accountId}/statement/export"}, produces = "text/csv")
    public org.springframework.http.ResponseEntity<String> getAccountStatementCsv(
            @PathVariable UUID accountId,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate from,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
            LocalDate to) {

        Account account = accountRepository.findById(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account not found"));

        AccountStatementResponse statement = computeStatement(account, from, to);
        String csv = formatCsv(account, statement);

        return org.springframework.http.ResponseEntity.ok()
                .header(org.springframework.http.HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"statement-" + account.getAccountNumber() + ".csv\"")
                .header(org.springframework.http.HttpHeaders.CONTENT_TYPE, "text/csv; charset=UTF-8")
                .body(csv);
    }

    private AccountStatementResponse computeStatement(Account account, LocalDate from, LocalDate to) {
        return statementService.computeStatement(account, from, to);
    }

    public static String formatCsv(Account account, AccountStatementResponse response) {
        StringBuilder csv = new StringBuilder();
        csv.append("Account Number,").append(account.getAccountNumber()).append("\n");
        csv.append("Opening Balance,").append(response.openingBalance()).append("\n");
        csv.append("Total Deposits,").append(response.totalDeposits()).append("\n");
        csv.append("Total Withdrawals,").append(response.totalWithdrawals()).append("\n");
        csv.append("Closing Balance,").append(response.closingBalance()).append("\n");
        csv.append("\n");
        csv.append("Transaction ID,Timestamp,Type,Amount,Balance After\n");
        if (response.transactions() != null) {
            for (BankingTransaction tx : response.transactions()) {
                csv.append(tx.getId()).append(",")
                   .append(tx.getCreatedAt()).append(",")
                   .append(tx.getTransactionType()).append(",")
                   .append(tx.getAmount()).append(",")
                   .append(tx.getBalanceAfter()).append("\n");
            }
        }
        return csv.toString();
    }
}
