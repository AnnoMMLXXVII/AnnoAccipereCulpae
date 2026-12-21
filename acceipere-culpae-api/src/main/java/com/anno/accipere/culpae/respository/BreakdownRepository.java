package com.anno.accipere.culpae.respository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownId;

@Repository(value = "breakdownRepository")
public interface BreakdownRepository extends JpaRepository<Breakdown, BreakdownId> {

}
