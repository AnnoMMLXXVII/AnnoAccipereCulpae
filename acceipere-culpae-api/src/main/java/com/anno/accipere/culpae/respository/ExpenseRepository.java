package com.anno.accipere.culpae.respository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.transaction.Transaction;

@Repository(value = "expenseRepository")
public interface ExpenseRepository extends JpaRepository<Transaction, Long> {

	@Query(value = "SELECT nextval('transaction_seq')", nativeQuery = true)
    Long getNextSequenceValue();
	
}
