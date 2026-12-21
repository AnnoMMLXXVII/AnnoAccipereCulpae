package com.anno.accipere.culpae.facade;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.respository.BreakdownAuditRepository;
import com.anno.accipere.culpae.respository.BreakdownRepository;
import com.anno.accipere.culpae.utils.ApplicationConstants.CRUD_ACTIONS;
import com.anno.accipere.culpae.utils.BreakdownsUtility;
import com.anno.accipere.culpae.utils.TransactionsUtility;

/**
 * Keeps the BREAKDOWNS totals and the BREAKDOWNS_AUDIT ledger in step with the
 * transactions, separately for each user. Every change goes through {@link #post}, which updates the
 * breakdown rows and writes one signed audit row per breakdown touched, so the
 * audit trail always explains the totals exactly.
 * <p>
 * Keys are matched case-insensitively ("Grocery" and "grocery" are one
 * category); the first spelling stored is kept.
 * <p>
 * This class holds no per-request state, so concurrent requests cannot mix their
 * audit rows.
 */
@Service(value = "breakdownFacade")
public class BreakdownFacade {

	private static final Logger logger = LogManager.getLogger();

	@Autowired(required = true)
	private BreakdownRepository repository;

	@Autowired(required = true)
	private BreakdownAuditRepository auditRepository;

	@PersistenceContext
	private EntityManager entityManager;

	// ---------------------------------------------------------------- reads

	@Transactional(readOnly = true)
	public Optional<List<Breakdown>> getAllBreakdowns(UUID userId) {
		return Optional.of(repository.findByUserId(Objects.requireNonNull(userId)));
	}

	@Transactional(readOnly = true)
	public Optional<List<Breakdown>> getAllBreakdownsBy(UUID userId, BREAKDOWN_TYPES type) {
		return Optional.of(repository.findByUserIdAndType(Objects.requireNonNull(userId), type));
	}

	/** The user's whole audit trail, oldest first. */
	@Transactional(readOnly = true)
	public Optional<List<BreakdownAudit>> getAllBreakdownAudit(UUID userId) {
		return Optional.of(auditRepository.findByUserIdOrderByCreatedAtAsc(Objects.requireNonNull(userId)));
	}

	/** One of the user's transactions' audit trail, oldest first. */
	@Transactional(readOnly = true)
	public Optional<List<BreakdownAudit>> getBreakdownAuditByTransactionId(UUID userId, Long transactionId) {
		return Optional.of(auditRepository.findByUserIdAndTransactionIdOrderByCreatedAtAsc(Objects.requireNonNull(userId),
				transactionId));
	}

	// ---------------------------------------------------------------- writes

	/** New transactions: adds them to the totals and writes ADD rows. */
	@Transactional
	public void recordInsert(UUID userId, List<Transaction> inserted) {
		post(userId, inserted.stream().map(t -> new Change(t, 1)).toList(), CRUD_ACTIONS.ADD);
	}

	/**
	 * Edited transaction: reverses the old values and adds the new ones. Writes
	 * UPDATE rows for both (old ones negative), under one change id.
	 */
	@Transactional
	public void recordUpdate(UUID userId, Transaction before, Transaction after) {
		post(userId, List.of(new Change(before, -1), new Change(after, 1)), CRUD_ACTIONS.UPDATE);
	}

	/** Deleted transaction: removes it from the totals and writes DELETE rows. */
	@Transactional
	public void recordDelete(UUID userId, Transaction deleted) {
		post(userId, List.of(new Change(deleted, -1)), CRUD_ACTIONS.DELETE);
	}

	private record Change(Transaction transaction, int sign) {
	}

	private static String lookupKey(BREAKDOWN_TYPES type, String key) {
		return type.name() + "|" + key.trim().toLowerCase(Locale.ROOT);
	}

	private void post(UUID userId, List<Change> changes, CRUD_ACTIONS action) {
		Objects.requireNonNull(userId, "User id is null!");
		for (Change c : changes) {
			// Defence in depth: a change can only ever touch its owner's totals.
			if (!userId.equals(c.transaction().getUserId())) {
				throw new IllegalStateException("Transaction does not belong to the user");
			}
		}
		String changeId = UUID.randomUUID().toString();
		// Load only the breakdown rows these changes touch (at most 4 per transaction),
		// not the whole table: a full load cost time on every write as the table grew.
		Set<String> lowerKeys = new java.util.HashSet<>();
		for (Change c : changes) {
			for (BREAKDOWN_TYPES type : BREAKDOWN_TYPES.values()) {
				String key = StringUtils.trim(BreakdownsUtility.builderBreakdownKey(c.transaction(), type));
				if (StringUtils.isNotBlank(key)) {
					lowerKeys.add(key.toLowerCase(Locale.ROOT));
				}
			}
		}
		Map<String, Breakdown> byKey = new HashMap<>();
		Set<Breakdown> existing = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		if (!lowerKeys.isEmpty()) {
			for (Breakdown b : repository.findByUserIdAndLowerKeyIn(userId, lowerKeys)) {
				byKey.putIfAbsent(lookupKey(b.getType(), b.getKey()), b);
				existing.add(b);
			}
		}
		Set<Breakdown> touched = new LinkedHashSet<>();
		List<BreakdownAudit> ledger = new ArrayList<>();

		for (Change c : changes) {
			Transaction t = c.transaction();
			int quantity = Objects.requireNonNullElse(t.getQuantity(), 0);
			BigDecimal amount = Objects.requireNonNullElse(t.getAmount(), BigDecimal.ZERO);
			for (BREAKDOWN_TYPES type : BREAKDOWN_TYPES.values()) {
				String key = StringUtils.trim(BreakdownsUtility.builderBreakdownKey(t, type));
				if (StringUtils.isBlank(key)) {
					continue;
				}
				String lk = lookupKey(type, key);
				Breakdown b = byKey.get(lk);
				if (b == null) {
					if (c.sign() < 0) {
						logger.warn("No {} breakdown to reverse for transaction {}", type, t.getTransactionId());
						continue;
					}
					b = new Breakdown();
					b.setUserId(userId);
					b.setKey(key);
					b.setType(type);
					b.setOccurrence(0);
					b.setTotal(BigDecimal.ZERO);
					b.setAverage(BigDecimal.ZERO);
					byKey.put(lk, b);
				}
				int dq = c.sign() * quantity;
				BigDecimal da = c.sign() < 0 ? amount.negate() : amount;
				b.setOccurrence(b.getOccurrence() + dq);
				b.setTotal(b.getTotal().add(da).setScale(TransactionsUtility.DEFAULT_SCALE, RoundingMode.HALF_UP));
				touched.add(b);
				ledger.add(auditRow(userId, b.getKey(), type, dq, da, quantity, amount, action, t.getTransactionId(), changeId));
			}
		}

		for (Breakdown b : touched) {
			boolean stored = existing.contains(b);
			if (b.getOccurrence() <= 0) {
				if (stored) {
					entityManager.remove(b);
				}
			} else {
				BreakdownsUtility.recalculateAverage(b);
				if (!stored) {
					// persist, not save(): save() on an assigned id runs a SELECT first.
					entityManager.persist(b);
				} // stored rows are managed: changes are flushed automatically
			}
		}
		auditRepository.saveAll(ledger);
	}

	private static BreakdownAudit auditRow(UUID userId, String key, BREAKDOWN_TYPES type, int occurrence, BigDecimal total,
			int quantity, BigDecimal amount, CRUD_ACTIONS action, Long transactionId, String changeId) {
		BreakdownAudit a = new BreakdownAudit();
		a.setUserId(userId);
		a.setKey(key);
		a.setType(type);
		a.setOccurrence(occurrence);
		a.setTotal(total);
		// Average of this row's own contribution: amount per unit.
		a.setAverage(quantity == 0 ? BigDecimal.ZERO
				: amount.divide(BigDecimal.valueOf(quantity), TransactionsUtility.DEFAULT_SCALE, RoundingMode.HALF_UP));
		a.setAction(action);
		a.setTransactionId(transactionId);
		a.setChangeId(changeId);
		return a;
	}
}
