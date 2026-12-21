package com.anno.accipere.culpae.respository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.Transaction;

@Repository(value = "expenseRepository")
public interface ExpenseRepository extends JpaRepository<Transaction, Long> {

	/** All rows for the grid, in a stable order. */
	List<Transaction> findAllByOrderByTransactionIdAsc();

	/** Rows on the given dates: the only ones a CSV import can duplicate. */
	List<Transaction> findByDateIn(Collection<String> dates);
}
