package com.anno.accipere.culpae.respository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownId;

/** TEST ONLY: every user's breakdowns. */
public interface AllBreakdowns extends JpaRepository<Breakdown, BreakdownId> {
}
