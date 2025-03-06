package com.anno.accipere.culpae.expenses.facade;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.anno.accipere.culpae.expenses.respository.ExpenseRepository;
import com.anno.accipere.culpae.model.transaction.Transaction;
import com.anno.accipere.culpae.pojo.transaction.TransactionRequestObject;
import com.anno.accipere.culpae.utils.TransactionsUtility;

@Service(value = "expenseFacade")
public class ExpenseFacade {

	@Autowired
	private ExpenseRepository repository;

	private Optional<List<Transaction>> list = null;

	public Optional<List<Transaction>> getAllTransactions() {
		return Optional.ofNullable(repository.findAll());
	}

	public Optional<Transaction> getTransactionById(Long transactionId) {
		Objects.requireNonNull(transactionId, "Expense Id is null!");
		return repository.findById(transactionId);
	}

	public Optional<Transaction> updateTransaction(Long transactionId, TransactionRequestObject object) {
		Objects.requireNonNull(object, "Expense object is null!");
		Optional<Transaction> t = this.getTransactionById(transactionId);
		if (t.isPresent()) {
			Transaction transaction = t.get();
			Transaction potentialTransaction = TransactionsUtility.mapObjectToDTO(object);
			boolean hasUpdated = TransactionsUtility.prehandleUpdateTransaction(transaction, potentialTransaction);
			if (hasUpdated) {
				repository.save(transaction);
			}
		}
		return getTransactionById(transactionId);
	}

	public Transaction insertTransaction(TransactionRequestObject object) {
		Objects.requireNonNull(object, "Expense object is null!");
		repository.save(TransactionsUtility.mapObjectToDTO(object));
		handleExecutorService();
		if (list.isPresent() && !list.get().isEmpty()) {
			return list.get().get(list.get().size() - 1);
		}
		return null;
	}

	public List<Transaction> insertTransaction(TransactionRequestObject[] object) {
		Objects.requireNonNull(object, "Expense object is null!");
		List<Transaction> list = Arrays.asList(object).parallelStream().map(e -> TransactionsUtility.mapObjectToDTO(e))
				.toList();
		int size = list.size();
		repository.saveAll(list);
		handleExecutorService();
		if (this.list.isPresent() && !this.list.get().isEmpty()) {
			list = new ArrayList<>(list.size());
			for (int i = 1; i <= size; i++) {
				list.add(this.list.get().get(this.list.get().size() - i));
			}
			return list;
		}
		return new ArrayList<>();
	}

	private void handleExecutorService() {
		try (ExecutorService executorService = Executors.newFixedThreadPool(4)) {
			long start = System.currentTimeMillis();
			executorService.execute(() -> {
				this.list = this.getAllTransactions();
			});
			long end = System.currentTimeMillis();
			executorService.shutdown();
			try {
				// Wait for tasks to complete
				if (!executorService.awaitTermination(10, TimeUnit.SECONDS)) {
					System.out.println("Timeout reached. Forcing shutdown...");
					executorService.shutdownNow(); // Force shutdown if tasks did not finish
				}
			} catch (InterruptedException e) {
				System.out.println("Shutdown interrupted. Forcing shutdown...");
				executorService.shutdownNow(); // Force shutdown on interruption
			}

			double time = ((end - start) / 1000.0);
			System.out.printf(">>>> Time : %5.3f\n", time);
		} catch (Exception ex) {
			System.err.println(ex.getMessage());
		}
	}

}
