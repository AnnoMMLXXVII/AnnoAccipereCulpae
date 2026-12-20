package com.anno.accipere.culpae.facade;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.anno.accipere.culpae.respository.ExpenseRepository;
import com.anno.accipere.culpae.utils.BreakdownsUtility;
import com.anno.accipere.culpae.utils.TransactionsUtility;
import com.anno.accipere.culpae.utils.TransactionsUtility.TransactionResultant;

@Service(value = "expenseFacade")
public class ExpenseFacade {

	private static final Logger logger = LogManager.getLogger();

	@Autowired(required = true)
	private ExpenseRepository repository;

	@Autowired(required = true)
	private BreakdownFacade breakdownFacade;

	private Optional<List<Transaction>> list = Optional.empty();

	public Optional<List<Transaction>> getAllTransactions() {
		getAllWithExecutorService();
		return list;
	}

	public Optional<Transaction> getTransactionById(Long transactionId) {
		Objects.requireNonNull(transactionId, "Transaction Id is null!");
		return repository.findById(transactionId);
	}

	/**
	 * Writes are serialised: the breakdown facade keeps per-request working state
	 * in fields, so two concurrent writes could otherwise mix their audit rows.
	 */
	@Transactional
	public synchronized Optional<Transaction> updateTransaction(Long transactionId, TransactionRequestObject object) {
		Objects.requireNonNull(object, "Expense object is null!");
		breakdownFacade.resetInterimState();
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
				breakdownFacade.replaceTransactionInBreakdowns(transaction, potentialTransaction);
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
		breakdownFacade.resetInterimState();
		List<Transaction> candidates = Arrays.stream(object).map(TransactionsUtility::mapObjectToDTO).toList();
		int skipped = 0;
		if (skipDuplicates) {
			Map<String, Integer> existing = new HashMap<>();
			for (Transaction t : repository.findAll()) {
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
		// saved all Transactions
		// Handle Breakdown and Audit below
		/**
		 * For every transaction inserted, 4 Breakdown rows will be created (audit)
		 * 
		 */
		List<BreakdownAudit> audits = Collections.synchronizedList(new ArrayList<>((inserted.size() * 4)));
		List<Breakdown> breakdowns = Collections.synchronizedList(new ArrayList<>());
		for (Transaction t : inserted) {
			List<BreakdownAudit> localAudits = BreakdownsUtility.buildBreakdownAuditObjects(t);
			audits.addAll(localAudits);
			breakdowns.addAll(localAudits.parallelStream().map(BreakdownsUtility::auditToBreakdown).toList());
		}
		breakdownFacade.setBreakdownObjects(audits);
		boolean isInserted = breakdownFacade.insertBreakdowns(breakdowns);
		if (isInserted && !inserted.isEmpty()) {
			return new InsertResult(Optional.ofNullable(inserted), skipped);
		}
		return new InsertResult(Optional.ofNullable(new ArrayList<>()), skipped);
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
		breakdownFacade.removeTransactionFromBreakdowns(t.get());
		repository.delete(t.get());
		return true;
	}

	private void getAllWithExecutorService() {
		try (ExecutorService executorService = Executors.newFixedThreadPool(2)) {
			Instant start = Instant.now();
			executorService.execute(() -> this.list = Optional.ofNullable(repository.findAll()));
			Instant end = Instant.now();
			executorService.shutdown();
			try {
				// Wait for tasks to complete
				if (!executorService.awaitTermination(10, TimeUnit.SECONDS)) {
					logger.info("Timeout reached. Forcing shutdown...");
					executorService.shutdownNow(); // Force shutdown if tasks did not finish
				}
			} catch (InterruptedException e) {
				logger.info("Shutdown interrupted. Forcing shutdown...");
				executorService.shutdownNow(); // Force shutdown on interruption
			}

			double time = (end.getNano() - start.getNano()) / (1_000_000.0);
			logger.info(String.format("Time : %5.6f\n", time));
		} catch (Exception ex) {
			logger.error(ex.getMessage());
		}
	}

}
