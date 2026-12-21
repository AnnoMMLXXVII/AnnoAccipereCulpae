package com.anno.accipere.culpae.respository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownId;

@Repository(value = "breakdownRepository")
public interface BreakdownRepository extends JpaRepository<Breakdown, BreakdownId> {

	List<Breakdown> findByType(BREAKDOWN_TYPES type);

	/**
	 * Only the breakdown rows a write touches (keys passed lower-cased), instead
	 * of the whole table. Callers filter by type.
	 */
	@Query("select b from BREAKDOWNS b where lower(b.key) in :keys")
	List<Breakdown> findByLowerKeyIn(@Param("keys") Collection<String> keys);
}
