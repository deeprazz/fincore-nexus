package com.fincore.notification_service.email;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface EmailLogRepository extends JpaRepository<EmailLog, UUID> {
    List<EmailLog> findTop100ByOrderByCreatedAtDesc();
    List<EmailLog> findByCustomerIdOrderByCreatedAtDesc(UUID customerId);
}
