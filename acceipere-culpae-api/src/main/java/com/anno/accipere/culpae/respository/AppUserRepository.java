package com.anno.accipere.culpae.respository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.AppUser;

import jakarta.persistence.LockModeType;

@Repository
public interface AppUserRepository extends JpaRepository<AppUser, UUID> {

	/** Emails are stored lower-cased; pass a lower-cased address. */
	Optional<AppUser> findByEmail(String email);

	/**
	 * Locks the user's row until the current database transaction ends. Every
	 * write to a user's data takes this lock first, so two writes for the same
	 * user (say an edit during a CSV import) run one after the other and their
	 * breakdown updates cannot interleave. Other users are not blocked.
	 */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select u.id from AppUser u where u.id = :id")
	Optional<UUID> lockById(@Param("id") UUID id);
}
