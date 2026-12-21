package com.anno.accipere.culpae.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.respository.AllAudits;
import com.anno.accipere.culpae.respository.AllBreakdowns;
import com.anno.accipere.culpae.respository.AllExpenses;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.testsupport.TestUsers;
import org.springframework.web.context.WebApplicationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The breakdown audit trail is a ledger of signed changes: ADD rows are +, DELETE
 * rows are -, and an edit writes a - row (old values) and a + row (new values).
 * Replaying every audit row must therefore rebuild the breakdown table exactly,
 * after any mix of inserts, edits and deletes.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class AuditTrailTest {

	MockMvc mvc;
	@Autowired WebApplicationContext context;
	@Autowired AppUserRepository users;
	@Autowired ObjectMapper json;
	@Autowired AllExpenses expenses;
	@Autowired AllBreakdowns breakdowns;
	@Autowired AllAudits audits;

	@BeforeEach
	void clean() {
		audits.deleteAll();
		breakdowns.deleteAll();
		expenses.deleteAll();
		users.deleteAll();
		mvc = TestUsers.mvcAs(context, TestUsers.create(users, "owner@example.test"));
	}

	static Map<String, Object> row(String date, String desc, int qty, double price, String source, String category) {
		Map<String, Object> m = new HashMap<>();
		m.put("date", date);
		m.put("description", desc);
		m.put("quantity", qty);
		m.put("price", price);
		m.put("source", source);
		m.put("category", category);
		return m;
	}

	JsonNode send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, Object body)
			throws Exception {
		String text = mvc.perform(req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
				.andReturn().getResponse().getContentAsString();
		return text.isEmpty() ? null : json.readTree(text);
	}

	long create(Map<String, Object> r) throws Exception {
		return send(post("/expense/"), r).get(0).get("transactionId").asLong();
	}

	/** Replaying the signed audit rows must give exactly the stored breakdowns. */
	void assertAuditReplaysToBreakdowns() {
		Map<String, Integer> occ = new HashMap<>();
		Map<String, BigDecimal> tot = new HashMap<>();
		for (BreakdownAudit a : audits.findAll()) {
			String k = a.getType() + "|" + a.getKey().toLowerCase(Locale.ROOT);
			occ.merge(k, a.getOccurrence(), Integer::sum);
			tot.merge(k, a.getTotal(), BigDecimal::add);
		}
		occ.values().removeIf(v -> v == 0);
		tot.entrySet().removeIf(e -> e.getValue().signum() == 0);
		tot.replaceAll((k, v) -> v.stripTrailingZeros());

		Map<String, Integer> bOcc = new HashMap<>();
		Map<String, BigDecimal> bTot = new HashMap<>();
		for (Breakdown b : breakdowns.findAll()) {
			String k = b.getType() + "|" + b.getKey().toLowerCase(Locale.ROOT);
			assertThat(bOcc).as("duplicate breakdown row for %s", k).doesNotContainKey(k);
			bOcc.put(k, b.getOccurrence());
			bTot.put(k, b.getTotal().stripTrailingZeros());
		}
		assertThat(bOcc).isEqualTo(occ);
		assertThat(bTot).isEqualTo(tot);
	}

	@Test
	void insertEditDeleteKeepsLedgerAndBreakdownsInStep() throws Exception {
		long water = create(row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Grocery"));
		create(row("01/02/2025", "Silk Soy", 1, 6.99, "Chase", "Grocery"));
		assertAuditReplaysToBreakdowns();

		send(put("/expense/" + water), row("02/01/2025", "WF Water", 2, 5.49, "Discover", "Drinks"));
		assertAuditReplaysToBreakdowns();

		send(put("/expense/" + water), row("02/01/2025", "WF Water", 4, 5.49, "Discover", "Drinks"));
		assertAuditReplaysToBreakdowns();

		mvc.perform(delete("/expense/" + water)).andExpect(status().isNoContent());
		assertAuditReplaysToBreakdowns();
	}

	@Test
	void editWritesUpdateRowsForOldAndNewValuesUnderOneChangeId() throws Exception {
		long id = create(row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Grocery"));
		send(put("/expense/" + id), row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Drinks"));

		List<BreakdownAudit> updates = audits.findAll().stream()
				.filter(a -> a.getAction().name().equals("UPDATE")).toList();
		// 4 breakdown types x (old row + new row)
		assertThat(updates).hasSize(8);
		assertThat(updates).allMatch(a -> a.getTransactionId() == id);
		assertThat(updates.stream().map(BreakdownAudit::getChangeId).distinct()).hasSize(1);
		assertThat(updates).filteredOn(a -> a.getKey().equals("Grocery"))
				.singleElement().satisfies(a -> {
					assertThat(a.getOccurrence()).isEqualTo(-3);
					assertThat(a.getTotal()).isEqualByComparingTo("-14.97");
				});
		assertThat(updates).filteredOn(a -> a.getKey().equals("Drinks"))
				.singleElement().satisfies(a -> assertThat(a.getOccurrence()).isEqualTo(3));
		assertThat(audits.findAll()).allMatch(a -> a.getCreatedAt() != null && a.getChangeId() != null);
	}

	@Test
	void noOpAndRejectedEditsWriteNoAuditRows() throws Exception {
		Map<String, Object> r = row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Grocery");
		long id = create(r);
		long before = audits.count();

		send(put("/expense/" + id), r); // nothing changed
		Map<String, Object> bad = row("01/01/2025", "WF Water", 0, 4.99, "Chase", "Grocery");
		mvc.perform(put("/expense/" + id).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(bad)))
				.andExpect(status().isBadRequest());

		assertThat(audits.count()).isEqualTo(before);
	}

	@Test
	void keysDifferingOnlyByCaseShareOneBreakdownAndReverseCleanly() throws Exception {
		// Same batch: "Grocery" and "grocery" are one category, not two rows.
		JsonNode saved = send(patch("/expense/"), List.of(
				row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Grocery"),
				row("01/02/2025", "Silk Soy", 1, 6.99, "chase", "grocery")));
		assertAuditReplaysToBreakdowns();

		// Separate request, other casing again.
		long tofu = create(row("01/03/2025", "Tofu", 2, 3.79, "CHASE", "GROCERY"));
		assertAuditReplaysToBreakdowns();

		// Deleting and editing the differently-cased rows must reverse their totals.
		mvc.perform(delete("/expense/" + tofu)).andExpect(status().isNoContent());
		assertAuditReplaysToBreakdowns();
		long soy = saved.get(1).get("transactionId").asLong();
		send(put("/expense/" + soy), row("01/02/2025", "Silk Soy", 2, 6.99, "chase", "grocery"));
		assertAuditReplaysToBreakdowns();
	}

	@Test
	void transactionTrailIsInOrderAndEndpointsWork() throws Exception {
		long id = create(row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Grocery"));
		send(put("/expense/" + id), row("01/01/2025", "WF Water", 2, 4.99, "Chase", "Grocery"));
		mvc.perform(delete("/expense/" + id)).andExpect(status().isNoContent());

		String text = mvc.perform(get("/breakdowns/audits/transactions/" + id)).andExpect(status().isOk())
				.andReturn().getResponse().getContentAsString();
		JsonNode trail = json.readTree(text);
		assertThat(trail).hasSize(16); // 4 ADD + 8 UPDATE + 4 DELETE
		List<String> actions = new java.util.ArrayList<>();
		trail.forEach(n -> actions.add(n.get("action").asText()));
		assertThat(actions.subList(0, 4)).containsOnly("ADD");
		assertThat(actions.subList(4, 12)).containsOnly("UPDATE");
		assertThat(actions.subList(12, 16)).containsOnly("DELETE");

		mvc.perform(get("/breakdowns/audits/")).andExpect(status().isOk());
		mvc.perform(get("/breakdowns/audits/transactions/999999")).andExpect(status().isNoContent());
	}
}
