package com.anno.accipere.culpae.facade;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.anno.accipere.culpae.respository.ExpenseRepository;
import com.anno.accipere.culpae.utils.TransactionsUtility;
import com.anno.accipere.culpae.utils.TransactionsUtility.TransactionResultant;

@Service(value = "expenseFacade")
public class ExpenseFacade {

	private static final Logger logger = LogManager.getLogger();

	@Autowired(required = true)
	private ExpenseRepository repository;

	@Autowired(required = true)
	private BreakdownFacade breakdownFacade;

	/** All rows in id order. Read-only transaction: no dirty checking on 1k+ rows. */
	@Transactional(readOnly = true)
	public Optional<List<Transaction>> getAllTransactions() {
		return Optional.of(repository.findAllByOrderByTransactionIdAsc());
	}

	public Optional<Transaction> getTransactionById(Long transactionId) {
		Objects.requireNonNull(transactionId, "Transaction Id is null!");
		return repository.findById(transactionId);
	}

	/**
	 * Writes are serialised so two edits of the same data cannot interleave their
	 * breakdown updates (each reads the current totals, then writes new ones).
	 */
	@Transactional
	public synchronized Optional<Transaction> updateTransaction(Long transactionId, TransactionRequestObject object) {
		Objects.requireNonNull(object, "Expense object is null!");
		Optional<Transaction> t = this.getTransactionById(transactionId);
		if (t.isPresent()) {
			Transaction transaction = t.get();
			Transaction potentialTransaction = TransactionsUtility.mapObjectToDTO(object);
			if (Objects.isNull(potentialTransaction.getTransactionId())) {
				potentialTransaction.setTransactionId(transactionId);
			}
			TransactionResultant resultant = TransactionsUtility.prehandleUpdateTransaction(transaction,
					potentialTransaction);
			if (Objects.equals(resultant.getChangeDetector().hasChangesBeenDetected(), Boolean.TRUE)) {
				// Reverse the old values out of the breakdowns, then add the new ones.
				// Runs before the save, so 'transaction' still holds the old values.
				breakdownFacade.recordUpdate(transaction, potentialTransaction);
				transaction = repository.save(potentialTransaction);
				return getTransactionById(transaction.getTransactionId());
			} else {
				logger.warn("No change was detected!");
				return t;
			}
		}
		return getTransactionById(transactionId);
	}

	@Transactional
	public Optional<List<Transaction>> insertTransaction(TransactionRequestObject... object) {
		return insertTransaction(false, object).inserted();
	}

	/** Outcome of a bulk insert: rows saved and rows skipped as duplicates. */
	public record InsertResult(Optional<List<Transaction>> inserted, int skippedDuplicates) {
	}

	/**
	 * Inserts transactions and updates breakdowns in one database transaction, so
	 * a failure part-way leaves no half-written data.
	 * <p>
	 * When {@code skipDuplicates} is true (CSV import), a row is only inserted if
	 * the database does not already hold it. Matching is count-based: if the file
	 * has the same purchase twice and the database has it once, one more copy is
	 * inserted. Re-importing the same file therefore adds nothing, while a file
	 * that extends an earlier one only adds the new rows ("fill in the gaps").
	 */
	@Transactional
	public synchronized InsertResult insertTransaction(boolean skipDuplicates, TransactionRequestObject... object) {
		Objects.requireNonNull(object, "Expense object is null!");
		List<Transaction> candidates = Arrays.stream(object).map(TransactionsUtility::mapObjectToDTO).toList();
		int skipped = 0;
		if (skipDuplicates) {
			Map<String, Integer> existing = new HashMap<>();
			// Only rows on the file's dates can be duplicates, so load just those.
			java.util.Set<String> dates = new java.util.HashSet<>();
			candidates.forEach(t -> dates.add(t.getDate()));
			for (Transaction t : repository.findByDateIn(dates)) {
				existing.merge(TransactionsUtility.duplicateSignature(t), 1, Integer::sum);
			}
			List<Transaction> fresh = new ArrayList<>(candidates.size());
			for (Transaction t : candidates) {
				String sig = TransactionsUtility.duplicateSignature(t);
				int left = existing.getOrDefault(sig, 0);
				if (left > 0) {
					existing.put(sig, left - 1);
					skipped++;
				} else {
					fresh.add(t);
				}
			}
			candidates = fresh;
		}
		if (candidates.isEmpty()) {
			return new InsertResult(Optional.of(new ArrayList<>()), skipped);
		}
		List<Transaction> inserted = repository.saveAll(candidates);
		breakdownFacade.recordInsert(inserted);
		return new InsertResult(Optional.of(inserted), skipped);
	}

	/**
	 * Deletes a transaction and reverses its effect on the breakdown totals.
	 *
	 * @return false if no transaction has that id
	 */
	@Transactional
	public synchronized boolean deleteTransaction(Long transactionId) {
		Objects.requireNonNull(transactionId, "Transaction Id is null!");
		Optional<Transaction> t = repository.findById(transactionId);
		if (t.isEmpty()) {
			return false;
		}
		breakdownFacade.recordDelete(t.get());
		repository.delete(t.get());
		return true;
	}


}
