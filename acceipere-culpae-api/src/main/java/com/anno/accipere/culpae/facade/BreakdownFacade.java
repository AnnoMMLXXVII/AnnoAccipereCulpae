package com.anno.accipere.culpae.facade;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.anno.accipere.culpae.constants.ACTIONS;
import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.respository.BreakdownAuditRepository;
import com.anno.accipere.culpae.respository.BreakdownRepository;
import com.anno.accipere.culpae.utils.BreakdownsUtility;
import com.anno.accipere.culpae.utils.OccurrenceDeterminant;

import lombok.RequiredArgsConstructor;

@Service(value = "breakdownFacade")
@RequiredArgsConstructor
public class BreakdownFacade {

	private static final Logger logger = LogManager.getLogger();

	private BreakdownRepository repository;
	private BreakdownAuditRepository auditRepository;
	private ExpenseFacade exepenseFacade;

	private Optional<List<Breakdown>> list; // where the Key is Unique!
	private List<BreakdownAudit> localAuditBreakdowns = Collections.synchronizedList(new ArrayList<>());
	private Optional<List<BreakdownAudit>> auditList;
	private Map<String, OccurrenceDeterminant> prehandlerOccurence;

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
			t = this.list.get().parallelStream().filter(e -> BreakdownsUtility.areTypesEqual(e.getType(), type))
					.toList();
		}
		return Optional.ofNullable(t);
	}

	public void setAuditBreakdownObjects(List<BreakdownAudit> objects) {
		if (!Objects.isNull(localAuditBreakdowns)) {
			localAuditBreakdowns.addAll(objects);
			logger.info("{}", localAuditBreakdowns.size());
		}
	}

	private void updateInterimBreakdownAuditActions(String key, ACTIONS action) {
		for (BreakdownAudit e : localAuditBreakdowns) {
			if (StringUtils.equalsIgnoreCase(e.getKey(), key)) {
				e.setAction(action);
				break;
			}
		}

	}

	private void updateLocalBreakdownAuditActions(ACTIONS action) {
		localAuditBreakdowns.forEach(e -> e.setAction(action));
	}

	public boolean insertAudit() {
		if (!localAuditBreakdowns.isEmpty()) {
			auditRepository.saveAll(localAuditBreakdowns);
			localAuditBreakdowns.clear();
			return true;
		}
		return false;
	}

	public void setOccurrencePrehandler(Map<String, OccurrenceDeterminant> prehandlerOccurence) {
		if (!Objects.isNull(prehandlerOccurence)) {
			this.prehandlerOccurence = prehandlerOccurence;
			logger.info("Prehandler Occurrence is set");
		}
	}

	public boolean insertBreakdown(Breakdown breakdown) {
		if (Objects.isNull(breakdown)) {
			throw new NullPointerException("Could not save breakdown: Null Pointer Exception!");
		}
		getAllWithExecutorService();
		if (list.isPresent()) {
			Breakdown incomingBreakdown = breakdown;
			Optional<Breakdown> optType = list.get().parallelStream()
					.filter(e -> BreakdownsUtility.breakdownsAreEqual(e, breakdown)).findFirst();
			if (optType.isPresent()) {
				Breakdown existingBreakdown = optType.get();
				BreakdownsUtility.updateBreakdownWhereByBreakdownType(existingBreakdown, breakdown);
				incomingBreakdown = existingBreakdown;
			}
			repository.save(incomingBreakdown);
			updateLocalBreakdownAuditActions(ACTIONS.ADD);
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
			List<Breakdown> insert = Collections.synchronizedList(new ArrayList<>(breakdowns.size()));
			for (Breakdown k : breakdowns) {
				Optional<Breakdown> opt = list.get().parallelStream()
						.filter(e -> BreakdownsUtility.breakdownsAreEqual(e, k)).findFirst();
				if (opt.isPresent()) {
					Breakdown b = opt.get();
					BreakdownsUtility.updateBreakdownWhereByBreakdownType(b, k);
					insert.add(b);
				} else {
					insert.add(k);
				}
			}
			if (!insert.isEmpty()) {
				repository.saveAll(insert);
				updateLocalBreakdownAuditActions(ACTIONS.ADD);
				insertAudit();
				return true;
			}
		}
		return false;
	}

	/**
	 * Need to update Breakdown list if Transaction updates one of the key
	 * fields<br>
	 * edge cases arise where a breakdown may have ONE occurence and then said
	 * breakdown changes. Thus the row for said breakdown should be removed. <br>
	 * 
	 * @param breakdowns
	 * @return
	 */
	@Transactional
	public synchronized boolean updateBreakdown(Long transactionId, final List<Breakdown> breakdowns) {
		if (Objects.isNull(breakdowns) || breakdowns.isEmpty()) {
			throw new NullPointerException("Could not save breakdowns: NPE");
		}
		getAllWithExecutorService();
		if (list.isPresent() && exepenseFacade.getTransactionById(transactionId).isPresent()) {
			List<Breakdown> insert = Collections.synchronizedList(new ArrayList<>(breakdowns.size()));
			List<String> remove = Collections.synchronizedList(new ArrayList<>(breakdowns.size()));
			for (Breakdown breakdown : breakdowns) {
				Breakdown incomingBreakdown = breakdown;
				String incomingBreakdownKey = incomingBreakdown.getKey();
				logger.info("Updating Breakdwon: {}::{}", incomingBreakdownKey, breakdown.getOccurrence());
				Optional<Breakdown> opt = list.get().parallelStream()
						.filter(e -> BreakdownsUtility.breakdownsAreEqual(e, breakdown)).findFirst();
				/**
				 * preHandlerOccurrence can fail checks and not properly keep correct record due
				 * to before/after edge case. <br>
				 * TransactionUtility#prehandleTransactionBreakdownKeys() scenario will result
				 * in the potential to delete and/or update.<br>
				 * TODO: Re-write this to be more clear<br>
				 */
				if (opt.isPresent()) {
					ACTIONS action = ACTIONS.UPDATE; // Default Update action
					Breakdown existingBreakdown = opt.get();
					if (prehandlerOccurence.containsKey(incomingBreakdownKey)) {
						OccurrenceDeterminant z = prehandlerOccurence.remove(incomingBreakdownKey);
						if (z.getOccurrenceChange().compareTo(Integer.valueOf(0)) != 0) {
							if (isOccurenceLessThanOrEqualToZero(existingBreakdown, z)) {
								remove.add(incomingBreakdownKey);
								action = ACTIONS.DELETE;
							} else {
								incomingBreakdown.setOccurrence(Math.addExact(existingBreakdown.getOccurrence(), -1));
								incomingBreakdown.setAverage(BigDecimal.ZERO);
								incomingBreakdown.setTotal(BigDecimal.ZERO);
							}
						} else {
							incomingBreakdown.setOccurrence(z.getOccurrenceChange());
						}
					}
					updateInterimBreakdownAuditActions(incomingBreakdownKey, action);
					BreakdownsUtility.updateBreakdownWhereByBreakdownType(existingBreakdown, incomingBreakdown);
					insert.add(existingBreakdown);
				} else {
					if (prehandlerOccurence.containsKey(incomingBreakdownKey)) {
						if (isOccurenceLessThanOrEqualToZero(incomingBreakdown,
								prehandlerOccurence.get(incomingBreakdownKey))) {
							remove.add(incomingBreakdownKey);
							updateInterimBreakdownAuditActions(incomingBreakdownKey, ACTIONS.DELETE);
						}
					} else {
//						if (prehandlerOccurence.containsKey(key)) {
						updateInterimBreakdownAuditActions(incomingBreakdownKey, ACTIONS.UPDATE);
						insert.add(incomingBreakdown);
					}
				}
			}
			// Update/Remove remaining Breakdown Keys
			for (Entry<String, OccurrenceDeterminant> entry : prehandlerOccurence.entrySet()) {
				final String key = entry.getKey();
				Optional<Breakdown> opt = this.list.get().parallelStream()
						.filter(e -> StringUtils.equalsIgnoreCase(e.getKey(), entry.getKey())).findFirst();
				if (opt.isPresent()) {
					Breakdown b = opt.get();
					if (isOccurenceLessThanOrEqualToZero(b, entry.getValue())) {
						remove.add(key);
						updateInterimBreakdownAuditActions(key, ACTIONS.DELETE);
					} else {
						Breakdown t = BreakdownsUtility.copyBreakdown(b);
						t.setOccurrence(entry.getValue().getOccurrenceChange());
						BreakdownsUtility.updateBreakdownWhereByBreakdownType(b, t);
						insert.add(t);
						updateInterimBreakdownAuditActions(key, ACTIONS.UPDATE);
					}
				}
			}

			if (!remove.isEmpty()) {
				for (String s : remove) {
					removeBreakdown(s);
				}
			}
			if (!insert.isEmpty()) {
				repository.saveAll(insert);
				insertAudit();
				return true;
			}
		}
		return false;
	}

	/**
	 * Retrieve all and filter and then delete by key
	 * 
	 * @param key
	 */
	public boolean removeBreakdown(String key) {
		if (Objects.isNull(key) || key.isEmpty()) {
			throw new NullPointerException("Could not remove breakdown: NPE");
		}
		getAllBreakdowns();
		if (this.list.isPresent()) {
			Optional<Breakdown> opt = this.list.get().parallelStream()
					.filter(e -> StringUtils.equalsIgnoreCase(key, e.getKey())).findFirst();
			if (opt.isPresent()) {
				repository.deleteById(key);
			}
		}
		return false;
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

	private static boolean isOccurenceLessThanOrEqualToZero(Breakdown a, OccurrenceDeterminant b) {
		return BreakdownsUtility.preCalculateTwoBreakdownOccurences(a, b).compareTo(Integer.valueOf(0)) <= 0;

	}

}
