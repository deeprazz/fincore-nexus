package com.fincore.kyc_service.audit;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface KycAuditRepository extends JpaRepository<KycAuditLog, Long> {
    Optional<KycAuditLog> findTopByOrderByIdDesc();
    List<KycAuditLog> findAllByOrderByIdAsc();
    List<KycAuditLog> findTop100ByOrderByIdDesc();
}
