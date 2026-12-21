package com.anno.accipere.culpae.respository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.repository.Repository;

import com.anno.accipere.culpae.model.BreakdownAudit;

/** The audit ledger, always per user. No unscoped methods on purpose. */
@org.springframework.stereotype.Repository(value = "breakdownAuditRepository")
public interface BreakdownAuditRepository extends Repository<BreakdownAudit, String> {

	List<BreakdownAudit> findByUserIdOrderByCreatedAtAsc(UUID userId);

	List<BreakdownAudit> findByUserIdAndTransactionIdOrderByCreatedAtAsc(UUID userId, Long transactionId);

	List<BreakdownAudit> saveAll(Iterable<BreakdownAudit> rows);
}
