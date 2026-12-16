package com.fincore.core_banking_services.customer;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fincore.core_banking_services.events.CustomerLoggedInEvent;
import com.fincore.core_banking_services.events.OutboxEvent;
import com.fincore.core_banking_services.events.OutboxEventRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final CustomerService customers;
    private final CustomerRepository customerRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final ObjectMapper objectMapper;
    private final LoginOtpService loginOtpService;

    public AuthController(CustomerService customers) {
        this(customers, null, null, null, null);
    }

    public AuthController(
            CustomerService customers,
            CustomerRepository customerRepository,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper) {
        this(customers, customerRepository, outboxEventRepository, objectMapper, null);
    }

    @Autowired
    public AuthController(
            CustomerService customers,
            CustomerRepository customerRepository,
            OutboxEventRepository outboxEventRepository,
            ObjectMapper objectMapper,
            LoginOtpService loginOtpService) {
        this.customers = customers;
        this.customerRepository = customerRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.objectMapper = objectMapper;
        this.loginOtpService = loginOtpService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public CustomerResponse register(@Valid @RequestBody CustomerRegistrationRequest request) {
        return customers.selfRegister(
                request.name(),
                request.email(),
                request.password(),
                request.phoneNumber(),
                request.aadhaarNumber(),
                request.panNumber()
        );
    }

    @GetMapping("/me")
    public AuthMeResponse me(
            Authentication authentication,
            @RequestParam(defaultValue = "true") boolean notify,
            HttpServletRequest request) {
        return handleAuthenticatedProfile(authentication, notify, request);
    }

    @PostMapping("/login")
    public AuthMeResponse login(
            Authentication authentication,
            @RequestParam(defaultValue = "true") boolean notify,
            HttpServletRequest request) {
        return handleAuthenticatedProfile(authentication, notify, request);
    }

    @PostMapping("/otp/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public LoginOtpService.OtpChallengeResult requestLoginOtp(
            Authentication authentication,
            HttpServletRequest request) {
        AuthMeResponse me = resolveAuthorities(authentication);
        if (!"CUSTOMER".equals(me.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email OTP login is enabled only for Customer Banking accounts");
        }
        if (loginOtpService == null || customerRepository == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "OTP service unavailable");
        }
        Customer customer = resolveCustomer(authentication.getName());
        return loginOtpService.requestLoginOtp(
                customer,
                extractClientIp(request),
                request != null ? request.getHeader("User-Agent") : "API Client"
        );
    }

    @PostMapping("/otp/verify")
    public AuthMeResponse verifyLoginOtp(
            Authentication authentication,
            @RequestBody OtpVerifyRequest body,
            HttpServletRequest request) {
        AuthMeResponse me = resolveAuthorities(authentication);
        if (!"CUSTOMER".equals(me.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email OTP login is enabled only for Customer Banking accounts");
        }
        if (loginOtpService == null || customerRepository == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "OTP service unavailable");
        }
        if (body == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "OTP verification payload is required");
        }
        Customer customer = resolveCustomer(authentication.getName());
        loginOtpService.verifyLoginOtp(customer, body.challengeId(), body.otp());
        emitCustomerLoginOutboxEvent(authentication.getName(), request);
        return me;
    }

    private Customer resolveCustomer(String principal) {
        return customerRepository.findByEmailIgnoreCase(principal)
                .or(() -> customerRepository.findByNameIgnoreCase(principal))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Customer account not found"));
    }

    private AuthMeResponse resolveAuthorities(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Not authenticated");
        }
        List<String> roles = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();

        String primaryRole = "CUSTOMER";
        if (roles.contains("ROLE_ADMIN")) {
            primaryRole = "ADMIN";
        } else if (roles.contains("ROLE_MANAGER")) {
            primaryRole = "MANAGER";
        } else if (roles.contains("ROLE_TELLER")) {
            primaryRole = "TELLER";
        }

        return new AuthMeResponse(authentication.getName(), primaryRole, roles);
    }

    private AuthMeResponse handleAuthenticatedProfile(
            Authentication authentication,
            boolean notify,
            HttpServletRequest request) {
        AuthMeResponse response = resolveAuthorities(authentication);
        if (notify && "CUSTOMER".equals(response.role())) {
            emitCustomerLoginOutboxEvent(authentication.getName(), request);
        }
        return response;
    }

    public record OtpVerifyRequest(UUID challengeId, String otp) {}

    private void emitCustomerLoginOutboxEvent(String principal, HttpServletRequest request) {
        if (customerRepository == null || outboxEventRepository == null || objectMapper == null || principal == null) {
            return;
        }
        try {
            customerRepository.findByEmailIgnoreCase(principal)
                    .or(() -> customerRepository.findByNameIgnoreCase(principal))
                    .ifPresent(customer -> {
                        try {
                            String clientIp = extractClientIp(request);
                            String userAgent = request != null ? request.getHeader("User-Agent") : "API Client";
                            CustomerLoggedInEvent event = new CustomerLoggedInEvent(
                                    UUID.randomUUID(),
                                    customer.getId(),
                                    customer.getName(),
                                    customer.getEmail(),
                                    "WEB_PORTAL",
                                    clientIp,
                                    userAgent,
                                    Instant.now()
                            );
                            String payload = objectMapper.writeValueAsString(event);
                            outboxEventRepository.save(new OutboxEvent(
                                    "CUSTOMER",
                                    customer.getId().toString(),
                                    "customer.logged_in",
                                    payload
                            ));
                        } catch (Exception ex) {
                            log.warn("Failed to enqueue login alert event cleanly: {}", ex.getMessage());
                        }
                    });
        } catch (Exception ex) {
            log.warn("Failed to resolve customer for login alert cleanly: {}", ex.getMessage());
        }
    }

    private String extractClientIp(HttpServletRequest request) {
        if (request == null) return "unknown";
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}
