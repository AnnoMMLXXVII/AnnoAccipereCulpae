package com.anno.accipere.culpae.respository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.breakdown.BreakdownAudit;

@Repository(value = "breakdownAuditRepository")
public interface BreakdownAuditRepository extends JpaRepository<BreakdownAudit, String> {

}
