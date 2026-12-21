package com.anno.accipere.culpae.respository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.EmailToken;

@Repository
public interface EmailTokenRepository extends JpaRepository<EmailToken, UUID> {

	Optional<EmailToken> findByTokenHash(String tokenHash);

	/** Marks every unused token of the user as used (after a successful verification). */
	@Modifying
	@Query("update EmailToken t set t.usedAt = :now where t.userId = :userId and t.usedAt is null")
	int retireAll(@Param("userId") UUID userId, @Param("now") Instant now);

	/** Removes long-expired tokens so the table does not grow forever. */
	@Modifying
	@Query("delete from EmailToken t where t.expiresAt < :before")
	int deleteExpiredBefore(@Param("before") Instant before);
}
