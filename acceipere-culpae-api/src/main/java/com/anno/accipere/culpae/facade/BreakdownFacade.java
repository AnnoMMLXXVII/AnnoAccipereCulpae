package com.anno.accipere.culpae.facade;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.model.BreakdownId;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.respository.BreakdownAuditRepository;
import com.anno.accipere.culpae.respository.BreakdownRepository;
import com.anno.accipere.culpae.utils.ApplicationConstants.CRUD_ACTIONS;
import com.anno.accipere.culpae.utils.BreakdownsUtility;

@Service(value = "breakdownFacade")
public class BreakdownFacade {

	private static final Logger logger = LogManager.getLogger();

	@Autowired(required = true)
	private BreakdownRepository repository;

	@Autowired(required = true)
	private BreakdownAuditRepository auditRepository;

	private Optional<List<Breakdown>> list; // where the Key is Unique!
	private List<BreakdownAudit> interimBreakdown = Collections.synchronizedList(new ArrayList<>());
	private Optional<List<BreakdownAudit>> auditList;

	public Optional<List<Breakdown>> getAllBreakdowns() {
		getAllWithExecutorService();
		return list;
	}

	public Optional<List<BreakdownAudit>> getAllBreakdownAudit() {
		getAllAuditWithExecutorService();
		return auditList;
	}

	public Optional<List<BreakdownAudit>> getBreakdownAuditByTransactionId(Long transactionId) {
		getAllAuditWithExecutorService();
		if (auditList.isPresent()) {
			return Optional.ofNullable(
					auditList.get().parallelStream().filter(e -> e.getTransactionId().equals(transactionId)).toList());
		}
		return Optional.empty();
	}

	public Optional<List<Breakdown>> getAllBreakdownsBy(BREAKDOWN_TYPES type) {
		getAllWithExecutorService();
		List<Breakdown> t = null;
		if (this.list.isPresent()) {
			t = this.list.get().parallelStream().filter(e -> Objects.equals(e.getType(), type)).toList();
		}
		return Optional.ofNullable(t);
	}

	public void setBreakdownObjects(List<BreakdownAudit> objects) {
		if (!Objects.isNull(interimBreakdown)) {
			interimBreakdown.addAll(objects);
			logger.info("{}", interimBreakdown.size());
		}
	}

	private void updateInterimBreakdownAuditActions(String key, CRUD_ACTIONS action) {
		for (BreakdownAudit e : interimBreakdown) {
			if (StringUtils.equalsIgnoreCase(e.getKey(), key)) {
				e.setAction(action);
				break;
			}
		}

	}

	private void updateInterimBreakdownAuditActions(CRUD_ACTIONS action) {
		interimBreakdown.forEach(e -> e.setAction(action));
	}

	/**
	 * Drops any audit rows left over from an earlier request that failed part-way,
	 * so they cannot be written against a later, unrelated transaction.
	 */
	public void resetInterimState() {
		interimBreakdown.clear();
	}

	/**
	 * Reverses a transaction's contribution to its four breakdown rows (category,
	 * description, month, source) and records a DELETE audit row for each.
	 * Breakdown rows that drop to zero occurrences are removed so they no longer
	 * appear in the visualisations.
	 */
	@Transactional
	public void removeTransactionFromBreakdowns(Transaction transaction) {
		Objects.requireNonNull(transaction, "Transaction is null!");
		List<BreakdownAudit> audits = new ArrayList<>(BREAKDOWN_TYPES.values().length);
		for (BREAKDOWN_TYPES type : BREAKDOWN_TYPES.values()) {
			String key = BreakdownsUtility.builderBreakdownKey(transaction, type);
			if (StringUtils.isBlank(key)) {
				continue;
			}
			BreakdownId id = new BreakdownId(key, type);
			Optional<Breakdown> opt = repository.findById(id);
			if (opt.isEmpty()) {
				logger.warn("No {} breakdown found for a deleted transaction", type);
				continue;
			}
			Breakdown b = opt.get();
			int quantity = Objects.requireNonNullElse(transaction.getQuantity(), 0);
			BigDecimal amount = Objects.requireNonNullElse(transaction.getAmount(), BigDecimal.ZERO);
			int remaining = b.getOccurrence() - quantity;
			if (remaining <= 0) {
				repository.deleteById(id);
			} else {
				b.setOccurrence(remaining);
				b.setTotal(b.getTotal().subtract(amount).max(BigDecimal.ZERO));
				BreakdownsUtility.recalculateAverage(b);
				repository.save(b);
			}
			BreakdownAudit audit = new BreakdownAudit();
			audit.setKey(key);
			audit.setType(type);
			audit.setOccurrence(quantity);
			audit.setTotal(amount);
			audit.setAverage(BigDecimal.ZERO);
			audit.setAction(CRUD_ACTIONS.DELETE);
			audit.setTransactionId(transaction.getTransactionId());
			audits.add(audit);
		}
		if (!audits.isEmpty()) {
			auditRepository.saveAll(audits);
		}
	}

	public boolean insertAudit() {
		if (!interimBreakdown.isEmpty()) {
			auditRepository.saveAll(interimBreakdown);
			interimBreakdown.clear();
			return true;
		}
		return false;
	}

	public boolean insertBreakdown(Breakdown breakdown) {
		if (Objects.isNull(breakdown)) {
			throw new NullPointerException("Could not save breakdown: Null Pointer Exception!");
		}
		getAllWithExecutorService();
		if (list.isPresent()) {
			Breakdown t = breakdown;
			Optional<Breakdown> optType = list.get().parallelStream()
					.filter(e -> BreakdownsUtility.breakdownsAreEqual(e, breakdown)).findFirst();
			if (optType.isPresent()) {
				Breakdown e = optType.get();
				BreakdownsUtility.updateBreakdownWhereByBreakdownType(e, breakdown);
				t = e;
			}
			repository.save(t);
			updateInterimBreakdownAuditActions(CRUD_ACTIONS.ADD);
			insertAudit();
			return true;
		}
		return false;
	}

	public boolean insertBreakdowns(final List<Breakdown> breakdowns) {
		if (Objects.isNull(breakdowns) || breakdowns.isEmpty()) {
			throw new NullPointerException("Could not save breakdowns: NPE");
		}
		getAllWithExecutorService();
		if (list.isPresent()) {
			// One entry per (key, type). Previously two rows in the same import with a
			// new key (e.g. two "Grocery" purchases) were saved separately and the last
			// one overwrote the first, so the first purchase was lost from the totals.
			Map<BreakdownId, Breakdown> merged = new LinkedHashMap<>();
			for (Breakdown k : breakdowns) {
				if (StringUtils.isBlank(k.getKey())) {
					continue;
				}
				BreakdownId id = new BreakdownId(k.getKey(), k.getType());
				Breakdown current = merged.get(id);
				if (current == null) {
					current = list.get().parallelStream().filter(e -> BreakdownsUtility.breakdownsAreEqual(e, k))
							.findFirst().orElse(null);
					if (current == null) {
						merged.put(id, k);
						continue;
					}
				}
				BreakdownsUtility.updateBreakdownWhereByBreakdownType(current, k);
				merged.put(id, current);
			}
			List<Breakdown> insert = new ArrayList<>(merged.values());
			if (!insert.isEmpty()) {
				repository.saveAll(insert);
				updateInterimBreakdownAuditActions(CRUD_ACTIONS.ADD);
				insertAudit();
				return true;
			}
		}
		return false;
	}

	/**
	 * Applies an edited transaction to the breakdowns by first reversing the old
	 * values, then adding the new ones. Totals, occurrences and averages therefore
	 * always equal what a fresh insert of the new values would produce, whatever
	 * fields changed. Audit rows are written as DELETE (old values) and UPDATE (new
	 * values).
	 */
	@Transactional
	public void replaceTransactionInBreakdowns(Transaction before, Transaction after) {
		removeTransactionFromBreakdowns(before);
		List<BreakdownAudit> audits = BreakdownsUtility.buildBreakdownAuditObjects(after);
		audits.forEach(e -> e.setAction(CRUD_ACTIONS.UPDATE));
		applyBreakdowns(audits);
	}

	/** Adds each audit row's values onto its breakdown row (creating it if new). */
	private void applyBreakdowns(List<BreakdownAudit> audits) {
		for (BreakdownAudit audit : audits) {
			if (StringUtils.isBlank(audit.getKey())) {
				continue;
			}
			Breakdown incoming = BreakdownsUtility.auditToBreakdown(audit);
			Optional<Breakdown> opt = repository.findById(new BreakdownId(audit.getKey(), audit.getType()));
			if (opt.isPresent()) {
				repository.save(BreakdownsUtility.updateBreakdownWhereByBreakdownType(opt.get(), incoming));
			} else {
				repository.save(incoming);
			}
		}
		auditRepository.saveAll(audits);
	}

	private synchronized void getAllWithExecutorService() {
		try (ExecutorService executorService = Executors.newFixedThreadPool(2)) {
			Instant start = Instant.now();
			executorService.execute(() -> {
				this.list = Optional.ofNullable(repository.findAll());
			});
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

	private synchronized void getAllAuditWithExecutorService() {
		try (ExecutorService executorService = Executors.newFixedThreadPool(2)) {
			long start = System.nanoTime();
			Future<List<BreakdownAudit>> future = executorService.submit(() -> auditRepository.findAll());
			auditList = Optional.of(future.get());
			long end = System.nanoTime();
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

			double time = (end - start) / (1_000_000);
			logger.info(String.format("Time : %5.6f\n", time));
		} catch (Exception ex) {
			logger.error(ex.getMessage());
		}
	}


}
