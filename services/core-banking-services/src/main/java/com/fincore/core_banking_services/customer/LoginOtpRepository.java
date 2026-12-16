package com.fincore.core_banking_services.customer;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface LoginOtpRepository extends JpaRepository<LoginOtp, UUID> {
    List<LoginOtp> findByCustomerIdAndUsedAtIsNull(UUID customerId);
}
