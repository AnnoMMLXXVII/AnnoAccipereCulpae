package com.anno.accipere.culpae.respository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.BreakdownAudit;

@Repository(value = "breakdownAuditRepository")
public interface BreakdownAuditRepository extends JpaRepository<BreakdownAudit, String> {

	List<BreakdownAudit> findAllByOrderByCreatedAtAsc();

	List<BreakdownAudit> findByTransactionIdOrderByCreatedAtAsc(Long transactionId);
}
