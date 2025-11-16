package com.anno.accipere.culpae.facade;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.respository.BreakdownAuditRepository;
import com.anno.accipere.culpae.respository.BreakdownRepository;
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
	public boolean updateBreakdown(final List<Breakdown> breakdowns) {
		if (Objects.isNull(breakdowns) || breakdowns.isEmpty()) {
			throw new NullPointerException("Could not save breakdowns: NPE");
		}
		getAllWithExecutorService();
		if (list.isPresent()) {

		}

		return false;

	}

	private void getAllWithExecutorService() {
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

	private void getAllAuditWithExecutorService() {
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
