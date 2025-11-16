package com.anno.accipere.culpae.facade;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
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

@Service(value = "expenseFacade")
public class ExpenseFacade {

	private static final Logger logger = LogManager.getLogger();

	@Autowired(required = true)
	private ExpenseRepository repository;

	@Autowired(required = true)
	private BreakdownFacade facade;

	private Optional<List<Transaction>> list = Optional.empty();

	public Optional<List<Transaction>> getAllTransactions() {
		getAllWithExecutorService();
		return list;
	}

	public Optional<Transaction> getTransactionById(Long transactionId) {
		Objects.requireNonNull(transactionId, "Transaction Id is null!");
		return repository.findById(transactionId);
	}

	@Transactional
	public Optional<Transaction> updateTransaction(Long transactionId, TransactionRequestObject object) {
		Objects.requireNonNull(object, "Expense object is null!");
		Optional<Transaction> t = this.getTransactionById(transactionId);
		if (t.isPresent()) {
			Transaction transaction = t.get();
			Transaction potentialTransaction = TransactionsUtility.mapObjectToDTO(object);
			if (Objects.isNull(potentialTransaction.getTransactionId())) {
				potentialTransaction.setTransactionId(transactionId);
			}
			if (TransactionsUtility.prehandleUpdateTransaction(transaction, potentialTransaction)
					.hasTransactionChanged()) {
				transaction = repository.save(potentialTransaction);
				List<BreakdownAudit> audits = Collections.synchronizedList(new ArrayList<>((4)));
				List<Breakdown> breakdowns = Collections.synchronizedList(new ArrayList<>());
				List<BreakdownAudit> localAudits = BreakdownsUtility.buildBreakdownAuditObjects(potentialTransaction);
				audits.addAll(localAudits);
				breakdowns.addAll(localAudits.parallelStream().map(BreakdownsUtility::auditToBreakdown).toList());
				facade.setBreakdownObjects(audits);
				boolean isInserted = facade.insertBreakdowns(breakdowns);
				if (isInserted) {
					return getTransactionById(potentialTransaction.getTransactionId());
				}
			} else {
				logger.warn("No change was detected!");
				return t;
			}
			return getTransactionById(potentialTransaction.getTransactionId());
		}
		return getTransactionById(transactionId);
	}

//	public Optional<Transaction> insertTransaction(Transaction object) {
////		Objects.requireNonNull(object, "Expense object is null!");
////		Transaction t = TransactionsUtility.mapObjectToDTO(object);
////		repository.save(t);
////		getAllWithExecutorService();
////		t = null;
////		if (list.isPresent() && !list.get().isEmpty()) {
////			t = list.get().get(list.get().size() - 1);
////		}
////		handleBreakdownInserts(t);
////		return Optional.ofNullable(t);
//		insertTransaction(new Transaction[] { object });
//	}

//	public synchronized void handleBreakdownInserts(Transaction t) {
//		if (!Objects.isNull(t)) {
//			final List<BreakdownAudit> audits = BreakdownsUtility.buildBreakdownObjects(t);
//			facade.setBreakdownObjects(audits);
//			final List<Breakdown> breakdowns = audits.parallelStream().map(BreakdownsUtility::auditToBreakdown)
//					.toList();
//			for (Breakdown e : breakdowns) {
//				facade.insertBreakdown(e);
//			}
//		}
//	}

	public Optional<List<Transaction>> insertTransaction(TransactionRequestObject... object) {
		Objects.requireNonNull(object, "Expense object is null!");
		List<Transaction> inserted = repository
				.saveAll(Arrays.asList(object).parallelStream().map(TransactionsUtility::mapObjectToDTO).toList());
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
		facade.setBreakdownObjects(audits);
		boolean isInserted = facade.insertBreakdowns(breakdowns);
		if (isInserted && !inserted.isEmpty()) {
			return Optional.ofNullable(inserted);
		}
		return Optional.ofNullable(new ArrayList<>());
	}

	private void getAllWithExecutorService() {
		try (ExecutorService executorService = Executors.newFixedThreadPool(4)) {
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

			double time = (end.getNano() - start.getNano()) / (1_000_000);
			logger.info(String.format("Time : %5.6f\n", time));
		} catch (Exception ex) {
			logger.error(ex.getMessage());
		}
	}

}
