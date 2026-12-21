package com.anno.accipere.culpae.respository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownId;

/** Breakdown totals, always per user. No unscoped methods on purpose. */
@org.springframework.stereotype.Repository(value = "breakdownRepository")
public interface BreakdownRepository extends Repository<Breakdown, BreakdownId> {

	List<Breakdown> findByUserId(UUID userId);

	List<Breakdown> findByUserIdAndType(UUID userId, BREAKDOWN_TYPES type);

	/**
	 * Only the user's breakdown rows a write touches (keys passed lower-cased),
	 * instead of the whole table. Callers filter by type.
	 */
	@Query("select b from BREAKDOWNS b where b.userId = :userId and lower(b.key) in :keys")
	List<Breakdown> findByUserIdAndLowerKeyIn(@Param("userId") UUID userId, @Param("keys") Collection<String> keys);
}
