package com.anno.accipere.culpae.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anno.accipere.culpae.auth.CurrentUser;
import com.anno.accipere.culpae.facade.ExpenseFacade;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.anno.accipere.culpae.response.ResponseHandler;

@EnableJpaRepositories
@RestController
@RequestMapping(value = "expense")
public class ExpenseController {

	/** Response header telling the UI how many CSV rows were skipped as already present. */
	public static final String SKIPPED_HEADER = "X-Skipped-Duplicates";

	@Autowired(required = true)
	private ExpenseFacade facade;

	@Autowired(required = true)
	private TransactionRequestValidator validator;

	/** Every call is scoped to the signed-in user. Another user's ids look like they don't exist (404). */
	@Autowired(required = true)
	private CurrentUser currentUser;

	@GetMapping(value = "/", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Transaction>> getAll() {
		Optional<List<Transaction>> expenses = facade.getAllTransactions(currentUser.id());
		return ResponseHandler.ofListResponse(expenses);
	}

	@GetMapping(value = "/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Transaction> getById(@PathVariable(required = true, value = "id") Long id) {
		Optional<Transaction> transaction = facade.getTransactionById(currentUser.id(), id);
		return ResponseHandler.ofEntityResponse(transaction);
	}

	@PostMapping(value = "/", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Transaction>> create(@RequestBody(required = true) TransactionRequestObject expense) {
		validator.validateOne(expense);
		Optional<List<Transaction>> opt = facade.insertTransaction(currentUser.id(), expense);
		ResponseHandler<Transaction> handler = optional -> {
			if (optional.isPresent()) {
				if (optional.get().isEmpty()) {
					return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
				} else {
					return ResponseEntity.status(HttpStatus.CREATED).body(optional.get());
				}
			}
			return ResponseEntity.badRequest().body(new ArrayList<>());
		};
		return handler.ofList(opt);
	}

	@PutMapping(value = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Transaction> update(@PathVariable(required = true, value = "id") Long transactionId,
			@RequestBody(required = true) TransactionRequestObject expense) {
		validator.validateOne(expense);
		Optional<Transaction> transaction = facade.updateTransaction(currentUser.id(), transactionId, expense);
		return ResponseHandler.ofEntityResponse(transaction);
	}

	/**
	 * Bulk insert, used by CSV import. Rows already in the database are skipped
	 * (see {@link ExpenseFacade#insertTransaction(java.util.UUID, boolean, TransactionRequestObject...)}),
	 * and the skipped count is returned in the {@value #SKIPPED_HEADER} header.
	 * Returns 201 with the new rows, or 204 if every row was already present.
	 */
	@PatchMapping(value = "/", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Transaction>> create(@RequestBody(required = true) TransactionRequestObject[] expense) {
		validator.validateMany(expense);
		ExpenseFacade.InsertResult result = facade.insertTransaction(currentUser.id(), true, expense);
		String skipped = String.valueOf(result.skippedDuplicates());
		List<Transaction> inserted = result.inserted().orElseGet(ArrayList::new);
		if (inserted.isEmpty()) {
			return ResponseEntity.status(HttpStatus.NO_CONTENT).header(SKIPPED_HEADER, skipped).build();
		}
		return ResponseEntity.status(HttpStatus.CREATED).header(SKIPPED_HEADER, skipped).body(inserted);
	}

	/** Deletes one row. 204 on success, 404 if the id does not exist. */
	@DeleteMapping(value = "/{id}")
	public ResponseEntity<Void> delete(@PathVariable(required = true, value = "id") Long transactionId) {
		if (facade.deleteTransaction(currentUser.id(), transactionId)) {
			return ResponseEntity.noContent().build();
		}
		return ResponseEntity.notFound().build();
	}
}
