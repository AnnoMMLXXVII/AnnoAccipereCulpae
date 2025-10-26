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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.facade.BreakdownFacade;
import com.anno.accipere.culpae.model.breakdown.Breakdown;
import com.anno.accipere.culpae.model.breakdown.BreakdownAudit;

@EnableJpaRepositories
@RestController
@RequestMapping(value = "breakdowns")
public class BreakdownController {

	@Autowired(required = true)
	private BreakdownFacade facade;

	@GetMapping(value = "/", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllBreakdowns() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdowns();
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

	@GetMapping(value = "/audits/", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<BreakdownAudit>> getAllAuditBreakdowns() {
		Optional<List<BreakdownAudit>> opt = facade.getAllBreakdownAudit();
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

	@GetMapping(value = "/categories", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllCategories() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(BREAKDOWN_TYPES.CATEGORY);
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

	@GetMapping(value = "/description", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllDescriptions() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(BREAKDOWN_TYPES.DESCRIPTION);
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

	@GetMapping(value = "/monthly", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllMonthly() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(BREAKDOWN_TYPES.MONTHLY);
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

	@GetMapping(value = "/source", produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<List<Breakdown>> getAllSources() {
		Optional<List<Breakdown>> opt = facade.getAllBreakdownsBy(BREAKDOWN_TYPES.SOURCE);
		if (opt.isPresent()) {
			if (opt.get().isEmpty()) {
				return new ResponseEntity<>(opt.get(), HttpStatus.NO_CONTENT);
			}
			return new ResponseEntity<>(opt.get(), HttpStatus.OK);
		}
		return new ResponseEntity<>(new ArrayList<>(), HttpStatus.BAD_REQUEST);
	}

}
