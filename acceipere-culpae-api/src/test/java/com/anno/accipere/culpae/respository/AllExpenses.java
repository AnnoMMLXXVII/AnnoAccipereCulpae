package com.anno.accipere.culpae.respository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.anno.accipere.culpae.model.Transaction;

/** TEST ONLY: every user's transactions. */
public interface AllExpenses extends JpaRepository<Transaction, Long> {
	List<Transaction> findAllByOrderByTransactionIdAsc();
}
