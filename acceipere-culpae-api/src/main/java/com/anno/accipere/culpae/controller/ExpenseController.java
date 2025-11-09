package com.anno.accipere.culpae.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anno.accipere.culpae.facade.ExpenseFacade;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.pojo.TransactionRequestObject;
import com.anno.accipere.culpae.response.ResponseHandler;

@EnableJpaRepositories
@RestController
@RequestMapping(value = "expense")
public class ExpenseController {

	@Autowired(required = true)
	private ExpenseFacade facade;

	@GetMapping(value = "/", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Transaction>> getAllExpenses() {
		Optional<List<Transaction>> expenses = facade.getAllTransactions();
		return ResponseHandler.ofListResponse(expenses);
	}

	@GetMapping(value = "/{transactionId}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Transaction> getExpense(
			@PathVariable(required = true, value = "transactionId") Long transactionId) {
		Optional<Transaction> transaction = facade.getTransactionById(transactionId);
		return ResponseHandler.ofEntityResponse(transaction);
	}

	@PostMapping(value = "/", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Transaction>> insertExpense(@RequestBody(required = true) TransactionRequestObject expense) {
		Optional<List<Transaction>> opt = facade.insertTransaction(expense);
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

	@PutMapping(value = "/{transactionId}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<Transaction> updateExpense(
			@PathVariable(required = true, value = "transactionId") Long transactionId,
			@RequestBody(required = true) TransactionRequestObject expense) {
		Optional<Transaction> transaction = facade.updateTransaction(transactionId, expense);
		return ResponseHandler.ofEntityResponse(transaction);
	}

	@PatchMapping(value = "/", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Transaction>> insertExpense(
			@RequestBody(required = true) TransactionRequestObject[] expense) {
		Optional<List<Transaction>> opt = facade.insertTransaction(expense);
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
}
