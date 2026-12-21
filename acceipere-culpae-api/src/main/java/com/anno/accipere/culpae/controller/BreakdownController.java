package com.anno.accipere.culpae.controller;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anno.accipere.culpae.auth.CurrentUser;
import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.facade.BreakdownFacade;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.response.ResponseHandler;

@EnableJpaRepositories
@RestController
@RequestMapping(value = "breakdowns")
public class BreakdownController {

	@Autowired(required = true)
	private BreakdownFacade facade;

	/** Every call is scoped to the signed-in user. */
	@Autowired(required = true)
	private CurrentUser currentUser;

	@GetMapping(value = "/", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllBreakdowns() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdowns(currentUser.id());
		return ResponseHandler.ofListResponse(opt);
	}

	@GetMapping(value = "/audits/", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<BreakdownAudit>> getAllAuditBreakdowns() {
		Optional<List<BreakdownAudit>> opt = facade.getAllBreakdownAudit(currentUser.id());
		return ResponseHandler.ofListResponse(opt);
	}

	@GetMapping(value = "/audits/transactions/{transactionId}", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<BreakdownAudit>> getAuditBreakdownsByTrasnactionBy(
			@PathVariable(value = "transactionId", required = true) Long transactionId) {
		Optional<List<BreakdownAudit>> opt = facade.getBreakdownAuditByTransactionId(currentUser.id(), transactionId);
		return ResponseHandler.ofListResponse(opt);
	}

	@GetMapping(value = "/categories", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllCategories() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(currentUser.id(), BREAKDOWN_TYPES.CATEGORY);
		return ResponseHandler.ofListResponse(opt);
	}

	@GetMapping(value = "/description", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllDescriptions() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(currentUser.id(), BREAKDOWN_TYPES.DESCRIPTION);
		return ResponseHandler.ofListResponse(opt);
	}

	@GetMapping(value = "/monthly", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllMonthly() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(currentUser.id(), BREAKDOWN_TYPES.MONTHLY);
		return ResponseHandler.ofListResponse(opt);
	}

	@GetMapping(value = "/source", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllSources() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(currentUser.id(), BREAKDOWN_TYPES.SOURCE);
		return ResponseHandler.ofListResponse(opt);
	}
}
