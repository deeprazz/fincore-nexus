package com.fincore.core_banking_services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.core_banking_services.account.Account;
import com.fincore.core_banking_services.account.AccountRepository;
import com.fincore.core_banking_services.account.AccountService;
import com.fincore.core_banking_services.account.AccountStatus;
import com.fincore.core_banking_services.customer.*;
import com.fincore.core_banking_services.events.OutboxEvent;
import com.fincore.core_banking_services.events.OutboxEventRepository;
import com.fincore.core_banking_services.transaction.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EmailEventsAndMonthEndTest {

    @Test
    void testAuthControllerEmitsCustomerLoginEventOnlyForCustomers() {
        CustomerService customerService = mock(CustomerService.class);
        CustomerRepository customerRepo = mock(CustomerRepository.class);
        OutboxEventRepository outboxRepo = mock(OutboxEventRepository.class);
        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

        Customer cust = new Customer("Ankit", "ankit@gmail.com", "hash");
        when(customerRepo.findByEmailIgnoreCase("ankit@gmail.com")).thenReturn(Optional.of(cust));

        AuthController controller = new AuthController(customerService, customerRepo, outboxRepo, mapper);
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.0.1.22");
        req.addHeader("User-Agent", "Mozilla/5.0");

        var customerAuth = new UsernamePasswordAuthenticationToken(
                "ankit@gmail.com", "pass", List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));
        AuthMeResponse custRes = controller.me(customerAuth, true, req);
        assertEquals("CUSTOMER", custRes.role());

        ArgumentCaptor<OutboxEvent> cap = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepo, times(1)).save(cap.capture());
        assertEquals("customer.logged_in", cap.getValue().getEventType());
        assertTrue(cap.getValue().getPayload().contains("ankit@gmail.com"));

        var tellerAuth = new UsernamePasswordAuthenticationToken(
                "teller", "pass", List.of(new SimpleGrantedAuthority("ROLE_TELLER")));
        AuthMeResponse tellerRes = controller.me(tellerAuth, true, req);
        assertEquals("TELLER", tellerRes.role());
        verifyNoMoreInteractions(outboxRepo);
    }

    @Test
    void testMonthEndSchedulerRunsStrictlyOnLastDayOfMonth() {
        StatementEmailService statementEmailService = mock(StatementEmailService.class);
        MonthEndStatementScheduler scheduler = new MonthEndStatementScheduler(statementEmailService, "Asia/Kolkata");

        assertFalse(scheduler.runForDate(LocalDate.of(2026, 12, 9)));
        assertFalse(scheduler.runForDate(LocalDate.of(2026, 2, 27)));
        verifyNoInteractions(statementEmailService);

        assertTrue(scheduler.runForDate(LocalDate.of(2026, 2, 28)));
        assertTrue(scheduler.runForDate(LocalDate.of(2024, 2, 29)));
        assertTrue(scheduler.runForDate(LocalDate.of(2026, 12, 31)));
        verify(statementEmailService, times(3)).dispatchMonthEndStatements(any(), eq("MONTH_END_AUTO"), eq(true), eq("scheduler"));
    }

    @Test
    void testCustomerPortalStatementEmailQueuesOutboxEvent() {
        CustomerRepository customerRepo = mock(CustomerRepository.class);
        AccountRepository accountRepo = mock(AccountRepository.class);
        AccountService accountService = mock(AccountService.class);
        BankingTransactionRepository txRepo = mock(BankingTransactionRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        OutboxEventRepository outboxRepo = mock(OutboxEventRepository.class);

        Customer cust = new Customer("Ankit", "ankit@gmail.com", "hash");
        cust.updateKycStatus(KycStatus.VERIFIED);

        Account acc = new Account();
        acc.setId(UUID.randomUUID());
        acc.setAccountNumber("1000-0000-0001");
        acc.setBalance(BigDecimal.valueOf(5000));
        acc.setStatus(AccountStatus.ACTIVE);
        acc.setCustomer(cust);

        when(customerRepo.findByEmailIgnoreCase("ankit@gmail.com")).thenReturn(Optional.of(cust));
        when(accountRepo.findById(acc.getId())).thenReturn(Optional.of(acc));
        when(txRepo.findByAccountIdOrderByCreatedAtDesc(acc.getId())).thenReturn(List.of());

        StatementService statementService = new StatementService(txRepo);
        StatementEmailService emailService = new StatementEmailService(
                accountRepo, statementService, outboxRepo, new ObjectMapper().findAndRegisterModules());
        CustomerPortalController portal = new CustomerPortalController(
                customerRepo, accountRepo, accountService, txRepo, encoder, statementService, emailService);

        var auth = new UsernamePasswordAuthenticationToken(
                "ankit@gmail.com", "pass", List.of(new SimpleGrantedAuthority("ROLE_CUSTOMER")));

        var res = portal.emailStatementForAccount(
                acc.getId(), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 9), auth);

        assertEquals(202, res.getStatusCode().value());
        assertEquals("an***@gmail.com", res.getBody().maskedEmail());
        assertEquals("XXXX-XXXX-0001", res.getBody().maskedAccount());

        ArgumentCaptor<OutboxEvent> cap = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outboxRepo, times(1)).save(cap.capture());
        assertEquals("statement.email.requested", cap.getValue().getEventType());
        assertFalse(cap.getValue().getPayload().contains("1000-0000-0001"));
    }
}
