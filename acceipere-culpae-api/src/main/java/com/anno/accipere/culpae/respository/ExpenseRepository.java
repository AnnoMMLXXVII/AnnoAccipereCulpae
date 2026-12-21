package com.anno.accipere.culpae.respository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

import com.anno.accipere.culpae.model.Transaction;

/**
 * Transactions, always read per user. On purpose this does not extend
 * JpaRepository: unscoped methods such as findAll() or findById() don't exist
 * here, so code cannot fetch another user's rows by mistake.
 */
@org.springframework.stereotype.Repository(value = "expenseRepository")
public interface ExpenseRepository extends Repository<Transaction, Long> {

	/** The user's rows for the grid, in a stable order. */
	List<Transaction> findByUserIdOrderByTransactionIdAsc(UUID userId);

	/** One row, only if it belongs to the user. */
	Optional<Transaction> findByUserIdAndTransactionId(UUID userId, Long transactionId);

	/** The user's rows on the given dates: the only ones a CSV import can duplicate. */
	List<Transaction> findByUserIdAndDateIn(UUID userId, Collection<String> dates);

	Transaction save(Transaction transaction);

	List<Transaction> saveAll(Iterable<Transaction> transactions);

	void delete(Transaction transaction);
}
