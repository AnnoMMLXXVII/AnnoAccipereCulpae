package com.anno.accipere.culpae.expenses.respository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.anno.accipere.culpae.model.transaction.Transaction;

@Repository(value = "expenseRepo")
public interface ExpenseRepository extends JpaRepository<Transaction, Long> {
	
}
