
package com.fincore.core_banking_services.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.core_banking_services.audit.AuditLog;
import com.fincore.core_banking_services.customer.Customer;
import com.fincore.core_banking_services.customer.CustomerRepository;
import com.fincore.core_banking_services.events.OutboxEvent;
import com.fincore.core_banking_services.events.OutboxEventRepository;
import com.fincore.core_banking_services.events.TransactionCompletedEvent;
import com.fincore.core_banking_services.transaction.AccountStatementResponse;
import com.fincore.core_banking_services.transaction.BankingTransaction;
import com.fincore.core_banking_services.transaction.BankingTransactionRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class AccountService {

    private final AccountRepository repository;
    private final CustomerRepository customerRepository;
    private final BankingTransactionRepository transactionRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final com.fincore.core_banking_services.audit.AuditService auditService;
    private final AccountBalanceCacheService balanceCacheService;

    @PersistenceContext
    private EntityManager entityManager;

    @org.springframework.beans.factory.annotation.Autowired
    public AccountService(
            AccountRepository repository,
            CustomerRepository customerRepository,
            BankingTransactionRepository transactionRepository,
            ApplicationEventPublisher eventPublisher,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper,
            com.fincore.core_banking_services.audit.AuditService auditService,
            AccountBalanceCacheService balanceCacheService) {
        this.repository = repository;
        this.customerRepository = customerRepository;
        this.transactionRepository = transactionRepository;
        this.eventPublisher = eventPublisher;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
        this.auditService = auditService;
        this.balanceCacheService = balanceCacheService;
    }

    public AccountService(
            AccountRepository repository,
            CustomerRepository customerRepository,
            BankingTransactionRepository transactionRepository,
            ApplicationEventPublisher eventPublisher,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper) {
        this(repository, customerRepository, transactionRepository, eventPublisher, outboxEventRepository, objectMapper, null, null);
    }

    public AccountService(
            AccountRepository repository,
            CustomerRepository customerRepository,
            BankingTransactionRepository transactionRepository,
            ApplicationEventPublisher eventPublisher) {
        this(repository, customerRepository, transactionRepository, eventPublisher, null, null, null, null);
    }

    private void audit(String action, String entityType, UUID entityId, String details) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String actor = authentication != null && authentication.isAuthenticated()
                ? authentication.getName() : "SYSTEM";
        if (auditService != null) {
            auditService.record(action, entityType, entityId, actor, details);
        } else if (entityManager != null) {
            entityManager.persist(new AuditLog(action, entityType, entityId, actor, details));
        }
    }

    public Optional<Account> getAccountById(UUID id) {
        return repository.findById(id);
    }

    public List<AccountResponse> getAccountsByCustomerId(UUID customerId) {
        return repository.findByCustomerId(customerId).stream()
                .map(a -> new AccountResponse(
                        a.getId(),
                        a.getAccountNumber(),
                        a.getBalance(),
                        a.getCustomer() != null ? a.getCustomer().getId() : null,
                        a.getStatus() != null ? a.getStatus().name() : "ACTIVE"))
                .collect(Collectors.toList());
    }

    // Reject transactions on frozen or closed accounts.
    private void requireActiveAccount(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalArgumentException(
                    "Account is " + account.getStatus()
                            + ". Only active accounts can perform transactions.");
        }
    }

    @Transactional
    public AccountResponse withdraw(UUID accountId, BigDecimal amount) {
        return withdraw(accountId, amount, null);
    }

    @Transactional
    public AccountResponse withdraw(UUID accountId, BigDecimal amount, UUID referenceId) {
        Account account = repository.findByIdForUpdate(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account does not exist"));

        requireActiveAccount(account);

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Withdrawal amount must be greater than zero");
        }

        if (account.getBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient balance");
        }

        BigDecimal newBalance = account.getBalance().subtract(amount);
        account.setBalance(newBalance);
        repository.save(account);
        if (balanceCacheService != null) {
            balanceCacheService.cacheBalance(account.getId(), newBalance);
        }

        BankingTransaction transaction = transactionRepository.save(new BankingTransaction(
                account.getId(),
                "WITHDRAWAL",
                amount,
                newBalance,
                referenceId
        ));
        publishTransactionCompleted(transaction, account);
        audit("WITHDRAWAL_COMPLETED", "ACCOUNT", account.getId(),
                "amount=" + amount + "; balanceAfter=" + newBalance);

        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCustomer() != null ? account.getCustomer().getId() : null,
                account.getStatus() != null ? account.getStatus().name() : "ACTIVE"
        );
    }

    @Transactional
    public AccountResponse executeDirectWithdrawal(UUID accountId, BigDecimal amount) {
        return withdraw(accountId, amount);
    }

    @Transactional
    public void executeDirectTransfer(UUID fromAccountId, UUID toAccountId, BigDecimal amount) {
        transfer(new TransferRequest(fromAccountId, toAccountId, amount));
    }

    @Transactional
    public AccountResponse deposit(UUID accountId, BigDecimal amount) {
        return deposit(accountId, amount, null);
    }

    @Transactional
    public AccountResponse deposit(UUID accountId, BigDecimal amount, UUID referenceId) {
        Account account = repository.findByIdForUpdate(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account does not exist"));

        requireActiveAccount(account);

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Deposit amount must be greater than zero");
        }

        BigDecimal newBalance = account.getBalance().add(amount);
        account.setBalance(newBalance);
        repository.save(account);
        if (balanceCacheService != null) {
            balanceCacheService.cacheBalance(account.getId(), newBalance);
        }

        BankingTransaction transaction = transactionRepository.save(new BankingTransaction(
                account.getId(),
                "DEPOSIT",
                amount,
                newBalance,
                referenceId
        ));
        publishTransactionCompleted(transaction, account);
        audit("DEPOSIT_COMPLETED", "ACCOUNT", account.getId(),
                "amount=" + amount + "; balanceAfter=" + newBalance);

        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCustomer() != null ? account.getCustomer().getId() : null,
                account.getStatus() != null ? account.getStatus().name() : "ACTIVE"
        );
    }

    @Transactional
    public void transfer(TransferRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Transfer request is required");
        }

        if (request.getFromAccountId() == null) {
            throw new IllegalArgumentException("Source account ID is required");
        }

        if (request.getToAccountId() == null) {
            throw new IllegalArgumentException("Destination account ID is required");
        }

        BigDecimal amount = request.getAmount();

        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Transfer amount must be greater than zero");
        }

        UUID fromId = request.getFromAccountId();
        UUID toId = request.getToAccountId();

        if (fromId.equals(toId)) {
            throw new IllegalArgumentException(
                    "Cannot transfer to the same account");
        }

        // Lock accounts in a consistent order to reduce deadlocks.
        Account fromAccount;
        Account toAccount;

        if (fromId.compareTo(toId) < 0) {
            fromAccount = repository.findByIdForUpdate(fromId)
                    .orElseThrow(() ->
                            new IllegalArgumentException(
                                    "Source account does not exist"));

            toAccount = repository.findByIdForUpdate(toId)
                    .orElseThrow(() ->
                            new IllegalArgumentException(
                                    "Destination account does not exist"));
        } else {
            toAccount = repository.findByIdForUpdate(toId)
                    .orElseThrow(() ->
                            new IllegalArgumentException(
                                    "Destination account does not exist"));

            fromAccount = repository.findByIdForUpdate(fromId)
                    .orElseThrow(() ->
                            new IllegalArgumentException(
                                    "Source account does not exist"));
        }

        // Both accounts must be active.
        requireActiveAccount(fromAccount);
        requireActiveAccount(toAccount);

        if (fromAccount.getBalance().compareTo(amount) < 0) {
            throw new IllegalArgumentException("Insufficient balance");
        }

        BigDecimal fromBalanceAfter =
                fromAccount.getBalance().subtract(amount);

        BigDecimal toBalanceAfter =
                toAccount.getBalance().add(amount);

        fromAccount.setBalance(fromBalanceAfter);
        toAccount.setBalance(toBalanceAfter);

        repository.save(fromAccount);
        repository.save(toAccount);

        if (balanceCacheService != null) {
            balanceCacheService.cacheBalance(fromAccount.getId(), fromBalanceAfter);
            balanceCacheService.cacheBalance(toAccount.getId(), toBalanceAfter);
        }

        UUID referenceId = UUID.randomUUID();

        // Both transaction records are saved within the same transaction.
        BankingTransaction outgoingTransaction = transactionRepository.save(
                new BankingTransaction(
                        fromAccount.getId(),
                        "TRANSFER_OUT",
                        amount,
                        fromBalanceAfter,
                        referenceId
                ));

        BankingTransaction incomingTransaction = transactionRepository.save(
                new BankingTransaction(
                        toAccount.getId(),
                        "TRANSFER_IN",
                        amount,
                        toBalanceAfter,
                        referenceId
                ));
        publishTransactionCompleted(outgoingTransaction, fromAccount);
        publishTransactionCompleted(incomingTransaction, toAccount);
        audit("TRANSFER_COMPLETED", "TRANSFER", referenceId,
                "fromAccountId=" + fromId + "; toAccountId=" + toId
                        + "; amount=" + amount);
    }

    private void publishTransactionCompleted(BankingTransaction transaction, Account account) {
        var customer = account != null ? account.getCustomer() : null;
        TransactionCompletedEvent event = new TransactionCompletedEvent(
                UUID.randomUUID(),
                transaction.getId(),
                transaction.getAccountId(),
                account != null ? TransactionCompletedEvent.maskAccountNumber(account.getAccountNumber()) : null,
                customer != null ? customer.getId() : null,
                customer != null ? customer.getName() : null,
                customer != null ? customer.getEmail() : null,
                transaction.getTransactionType(),
                transaction.getAmount(),
                transaction.getBalanceAfter(),
                transaction.getReferenceId(),
                transaction.getCreatedAt()
        );
        if (eventPublisher != null) {
            eventPublisher.publishEvent(event);
        }
        if (outboxEventRepository != null && objectMapper != null) {
            try {
                String payload = objectMapper.writeValueAsString(event);
                outboxEventRepository.save(new OutboxEvent(
                        "ACCOUNT",
                        transaction.getAccountId().toString(),
                        "transaction.completed",
                        payload
                ));
            } catch (Exception e) {
                throw new IllegalStateException("Failed to write to transactional outbox", e);
            }
        }
    }

    private void validateInitialBalance(BigDecimal balance) {
        if (balance == null) {
            throw new IllegalArgumentException("Initial balance is required");
        }

        if (balance.signum() < 0) {
            throw new IllegalArgumentException(
                    "Initial balance cannot be negative");
        }
    }

    private void validateAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            throw new IllegalArgumentException("Account number is required");
        }
    }

    /**
     * Permanently claims a customer's one-time account creation entitlement.
     * The database primary key prevents concurrent duplicate claims.
     */
    private void claimAccountEntitlement(UUID customerId) {
        int inserted = entityManager.createNativeQuery("""
                INSERT INTO customer_account_entitlement (customer_id)
                VALUES (:customerId)
                ON CONFLICT (customer_id) DO NOTHING
                """)
                .setParameter("customerId", customerId)
                .executeUpdate();

        if (inserted == 0) {
            throw new IllegalArgumentException(
                    "This customer has already used their one-time account "
                            + "creation entitlement. Closed accounts cannot "
                            + "be replaced with new accounts.");
        }
    }

    private Account saveNewAccount(
            String accountNumber,
            BigDecimal initialBalance,
            Customer customer) {

        validateInitialBalance(initialBalance);
        validateAccountNumber(accountNumber);

        if (customer == null) {
            throw new IllegalArgumentException("Customer is required");
        }
        if (customer.getKycStatus() != com.fincore.core_banking_services.customer.KycStatus.VERIFIED) {
            throw new IllegalArgumentException("Customer KYC must be VERIFIED before an account can be opened");
        }

        if (repository.existsByAccountNumber(accountNumber)) {
            throw new IllegalArgumentException("Account number already exists");
        }

        Account account = new Account();
        account.setAccountNumber(accountNumber);
        account.setBalance(initialBalance);
        account.setCustomer(customer);
        account.setStatus(AccountStatus.ACTIVE);

        Account saved = repository.save(account);
        audit("ACCOUNT_CREATED", "ACCOUNT", saved.getId(),
                "accountNumber=" + saved.getAccountNumber()
                        + "; initialBalance=" + saved.getBalance()
                        + "; customerId=" + customer.getId());
        return saved;
    }

    @Transactional
    public Account createAccount(
            String accountNumber,
            BigDecimal initialBalance,
            Customer customer) {

        validateInitialBalance(initialBalance);
        validateAccountNumber(accountNumber);

        if (customer == null || customer.getId() == null) {
            throw new IllegalArgumentException("Customer is required");
        }

        Customer persistedCustomer =
                customerRepository.findById(customer.getId())
                        .orElseThrow(() ->
                                new IllegalArgumentException("Customer not found"));

        claimAccountEntitlement(persistedCustomer.getId());

        return saveNewAccount(
                accountNumber,
                initialBalance,
                persistedCustomer
        );
    }

    public Optional<AccountResponse> getAccountResponseById(UUID id) {
        return repository.findById(id)
                .map(account -> new AccountResponse(
                        account.getId(),
                        account.getAccountNumber(),
                        account.getBalance(),
                        account.getCustomer() != null ? account.getCustomer().getId() : null,
                        account.getStatus() != null ? account.getStatus().name() : "ACTIVE"
                ));
    }

    public Optional<CachedAccountResponse> getAccountResponseWithCacheCheck(UUID id) {
        if (id == null) return Optional.empty();

        if (balanceCacheService != null) {
            Optional<BigDecimal> cachedBalance = balanceCacheService.getCachedBalance(id);
            if (cachedBalance.isPresent()) {
                return repository.findById(id).map(account ->
                        new CachedAccountResponse(
                                new AccountResponse(
                                        account.getId(),
                                        account.getAccountNumber(),
                                        cachedBalance.get(),
                                        account.getCustomer() != null ? account.getCustomer().getId() : null,
                                        account.getStatus() != null ? account.getStatus().name() : "ACTIVE"),
                                true
                        )
                );
            }
        }

        return repository.findById(id).map(account -> {
            if (balanceCacheService != null) {
                balanceCacheService.cacheBalance(account.getId(), account.getBalance());
            }
            return new CachedAccountResponse(
                    new AccountResponse(
                            account.getId(),
                            account.getAccountNumber(),
                            account.getBalance(),
                            account.getCustomer() != null ? account.getCustomer().getId() : null,
                            account.getStatus() != null ? account.getStatus().name() : "ACTIVE"),
                    false
            );
        });
    }

    public List<AccountResponse> getAllAccounts() {
        return repository.findAll()
                .stream()
                .map(account -> new AccountResponse(
                        account.getId(),
                        account.getAccountNumber(),
                        account.getBalance(),
                        account.getCustomer() != null ? account.getCustomer().getId() : null,
                        account.getStatus() != null ? account.getStatus().name() : "ACTIVE"
                ))
                .collect(Collectors.toList());
    }

    @Transactional
    public Account createAccount(CreateAccountRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Account request is required");
        }

        if (request.getCustomerId() == null) {
            throw new IllegalArgumentException("Customer ID is required");
        }

        Customer customer =
                customerRepository.findById(request.getCustomerId())
                        .orElseThrow(() ->
                                new IllegalArgumentException("Customer not found"));

        if (customer.getKycStatus() != com.fincore.core_banking_services.customer.KycStatus.VERIFIED) {
            throw new IllegalArgumentException("Customer KYC must be VERIFIED before opening an account");
        }

        validateInitialBalance(request.getInitialBalance());

        // Claim before generating the account number.
        claimAccountEntitlement(customer.getId());

        String accountNumber = String.format(
                "%012d",
                repository.getNextAccountNumber()
        );

        return saveNewAccount(
                accountNumber,
                request.getInitialBalance(),
                customer
        );
    }


    @Transactional
    public AccountResponse freezeAccount(UUID accountId) {
        Account account = repository.findByIdForUpdate(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account does not exist"));

        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalArgumentException(
                    "Only active accounts can be frozen");
        }

        account.setStatus(AccountStatus.FROZEN);
        repository.save(account);
        audit("ACCOUNT_FROZEN", "ACCOUNT", account.getId(),
                "accountNumber=" + account.getAccountNumber());

        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCustomer() != null ? account.getCustomer().getId() : null,
                "FROZEN");
    }

    @Transactional
    public AccountResponse unfreezeAccount(UUID accountId) {
        Account account = repository.findByIdForUpdate(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account does not exist"));

        if (account.getStatus() != AccountStatus.FROZEN) {
            throw new IllegalArgumentException(
                    "Only frozen accounts can be unfrozen");
        }

        account.setStatus(AccountStatus.ACTIVE);
        repository.save(account);
        audit("ACCOUNT_UNFROZEN", "ACCOUNT", account.getId(),
                "accountNumber=" + account.getAccountNumber());

        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCustomer() != null ? account.getCustomer().getId() : null,
                "ACTIVE");
    }

    @Transactional
    public AccountResponse closeAccount(UUID accountId) {
        Account account = repository.findByIdForUpdate(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account does not exist"));

        if (account.getStatus() == AccountStatus.CLOSED) {
            throw new IllegalArgumentException("Account is already closed");
        }

        if (account.getBalance().compareTo(BigDecimal.ZERO) != 0) {
            throw new IllegalArgumentException(
                    "Account balance must be zero before closing. "
                            + "Current balance: " + account.getBalance());
        }

        account.setStatus(AccountStatus.CLOSED);
        repository.save(account);
        if (balanceCacheService != null) {
            balanceCacheService.evictBalance(account.getId());
        }
        audit("ACCOUNT_CLOSED", "ACCOUNT", account.getId(),
                "accountNumber=" + account.getAccountNumber());

        return new AccountResponse(
                account.getId(),
                account.getAccountNumber(),
                account.getBalance(),
                account.getCustomer() != null ? account.getCustomer().getId() : null,
                "CLOSED");
    }


    @Transactional(readOnly = true)
    public AccountStatementResponse getStatement(
            UUID accountId,
            LocalDate from,
            LocalDate to) {

        if (from == null || to == null) {
            throw new IllegalArgumentException(
                    "Statement start and end dates are required");
        }

        if (from.isAfter(to)) {
            throw new IllegalArgumentException(
                    "Start date must be on or before end date");
        }

        Account account = repository.findById(accountId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Account does not exist"));

        Instant fromInstant = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant toExclusive = to.plusDays(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();

        List<BankingTransaction> transactions =
                transactionRepository
                        .findByAccountIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtAsc(
                                accountId,
                                fromInstant,
                                toExclusive
                        );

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
        BigDecimal closingBalance = transactions.isEmpty() ? account.getBalance() : transactions.get(transactions.size() - 1).getBalanceAfter();
        BigDecimal openingBalance = closingBalance.subtract(deposits).add(withdrawals);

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
