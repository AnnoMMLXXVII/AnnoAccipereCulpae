package com.anno.accipere.culpae.respository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.anno.accipere.culpae.model.BreakdownAudit;

/** TEST ONLY: every user's audit rows. */
public interface AllAudits extends JpaRepository<BreakdownAudit, String> {
}
