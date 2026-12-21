package com.anno.accipere.culpae.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.anno.accipere.culpae.auth.AuthenticatedUser;
import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.BreakdownAudit;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.respository.AllAudits;
import com.anno.accipere.culpae.respository.AllBreakdowns;
import com.anno.accipere.culpae.respository.AllExpenses;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.testsupport.TestUsers;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Two users, Alice and Bob. Bob must never see, change or delete Alice's data,
 * and to Bob her rows look like they don't exist (404, not 403).
 */
@SpringBootTest
@ActiveProfiles("h2")
class CrossUserIsolationTest {

	@Autowired WebApplicationContext context;
	@Autowired ObjectMapper json;
	@Autowired AppUserRepository users;
	@Autowired AllExpenses expenses;
	@Autowired AllBreakdowns breakdowns;
	@Autowired AllAudits audits;

	AuthenticatedUser alice;
	AuthenticatedUser bob;
	MockMvc asAlice;
	MockMvc asBob;
	MockMvc anonymous;

	@BeforeEach
	void setUp() {
		audits.deleteAll();
		breakdowns.deleteAll();
		expenses.deleteAll();
		users.deleteAll();
		alice = TestUsers.create(users, "alice@example.test");
		bob = TestUsers.create(users, "bob@example.test");
		asAlice = TestUsers.mvcAs(context, alice);
		asBob = TestUsers.mvcAs(context, bob);
		anonymous = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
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

	long create(MockMvc mvc, Map<String, Object> body) throws Exception {
		String text = mvc.perform(post("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return json.readTree(text).get(0).get("transactionId").asLong();
	}

	JsonNode getJson(MockMvc mvc, String path) throws Exception {
		String text = mvc.perform(get(path)).andReturn().getResponse().getContentAsString();
		return text.isEmpty() ? json.createArrayNode() : json.readTree(text);
	}

	@Test
	void otherUsersRowsLookMissing() throws Exception {
		long id = create(asAlice, row("01/01/2026", "Rent", 1, 1200.00, "Bank", "Housing"));
		String edit = json.writeValueAsString(row("01/01/2026", "Hijacked", 1, 1.00, "Bank", "Housing"));

		asBob.perform(get("/expense/" + id)).andExpect(status().isNotFound());
		asBob.perform(put("/expense/" + id).contentType(MediaType.APPLICATION_JSON).content(edit)).andExpect(status().isNotFound());
		asBob.perform(delete("/expense/" + id)).andExpect(status().isNotFound());
		asBob.perform(get("/breakdowns/audits/transactions/" + id)).andExpect(status().isNoContent());

		// Alice's row is untouched.
		Transaction stored = expenses.findById(id).orElseThrow();
		assertThat(stored.getDescription()).isEqualTo("Rent");
		assertThat(stored.getUserId()).isEqualTo(alice.id());
		asAlice.perform(get("/expense/" + id)).andExpect(status().isOk());
	}

	@Test
	void listsBreakdownsAndAuditsOnlyShowOwnRows() throws Exception {
		create(asAlice, row("01/01/2026", "Rent", 1, 1200.00, "Bank", "Housing"));
		create(asAlice, row("01/02/2026", "Coffee", 2, 3.50, "Cash", "Food"));
		create(asBob, row("01/03/2026", "Book", 1, 20.00, "Card", "Hobby"));

		assertThat(getJson(asBob, "/expense/")).hasSize(1);
		assertThat(getJson(asBob, "/expense/").get(0).get("description").asText()).isEqualTo("Book");
		assertThat(getJson(asAlice, "/expense/")).hasSize(2);
		for (String path : List.of("/breakdowns/", "/breakdowns/categories", "/breakdowns/description",
				"/breakdowns/monthly", "/breakdowns/source", "/breakdowns/audits/")) {
			String bobs = getJson(asBob, path).toString();
			assertThat(bobs).as(path).doesNotContain("Rent", "Coffee", "Housing", "Food", "Bank", "Cash");
		}
		// Owner ids are never sent to the browser.
		assertThat(getJson(asAlice, "/expense/").toString()).doesNotContain("userId", alice.id().toString());
		assertThat(getJson(asAlice, "/breakdowns/").toString()).doesNotContain("userId", alice.id().toString());
		assertThat(getJson(asAlice, "/breakdowns/audits/").toString()).doesNotContain("userId", alice.id().toString());
	}

	@Test
	void forgedOwnerInBodyIsIgnored() throws Exception {
		Map<String, Object> forged = row("01/01/2026", "Sneaky", 1, 5.00, "Cash", "Misc");
		forged.put("userId", alice.id().toString());
		forged.put("transactionId", 999999);
		long id = create(asBob, forged);
		assertThat(expenses.findById(id).orElseThrow().getUserId()).isEqualTo(bob.id());
		assertThat(getJson(asAlice, "/expense/")).isEmpty();

		forged.put("description", "Sneaky bulk");
		asBob.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(List.of(forged))))
				.andExpect(status().isCreated());
		assertThat(expenses.findAll()).allMatch(t -> t.getUserId().equals(bob.id()));
	}

	@Test
	void sameKeysForTwoUsersDoNotCollideAndEachLedgerBalances() throws Exception {
		long a = create(asAlice, row("01/01/2026", "Rent", 1, 1200.00, "Bank", "Housing"));
		create(asBob, row("01/01/2026", "Rent", 1, 800.00, "Bank", "Housing"));
		asAlice.perform(delete("/expense/" + a)).andExpect(status().isNoContent());

		List<Breakdown> bobs = breakdowns.findAll().stream().filter(b -> b.getUserId().equals(bob.id())).toList();
		assertThat(bobs).filteredOn(b -> b.getKey().equals("Housing")).singleElement()
				.satisfies(b -> assertThat(b.getTotal()).isEqualByComparingTo("800.00"));
		assertThat(breakdowns.findAll()).noneMatch(b -> b.getUserId().equals(alice.id()));

		// Per user, replaying the audit ledger gives exactly that user's breakdowns.
		for (AuthenticatedUser u : List.of(alice, bob)) {
			Map<String, BigDecimal> replay = new HashMap<>();
			for (BreakdownAudit row : audits.findAll()) {
				if (row.getUserId().equals(u.id())) {
					replay.merge(row.getType() + "|" + row.getKey().toLowerCase(), row.getTotal(), BigDecimal::add);
				}
			}
			replay.values().removeIf(v -> v.signum() == 0);
			Map<String, BigDecimal> stored = new HashMap<>();
			for (Breakdown b : breakdowns.findAll()) {
				if (b.getUserId().equals(u.id())) {
					stored.put(b.getType() + "|" + b.getKey().toLowerCase(), b.getTotal());
				}
			}
			assertThat(replay.keySet()).isEqualTo(stored.keySet());
			stored.forEach((k, v) -> assertThat(replay.get(k)).isEqualByComparingTo(v));
		}
	}

	@Test
	void reimportDuplicateCheckIsPerUser() throws Exception {
		Map<String, Object> r = row("01/05/2026", "Gym", 1, 30.00, "Card", "Health");
		create(asAlice, r);
		// Bob importing the same row is not a duplicate of Alice's.
		asBob.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(List.of(r))))
				.andExpect(status().isCreated());
		assertThat(getJson(asBob, "/expense/")).hasSize(1);
	}

	@Test
	void everyDataEndpointNeedsSignIn() throws Exception {
		for (String path : List.of("/expense/", "/expense/1", "/breakdowns/", "/breakdowns/categories",
				"/breakdowns/audits/", "/breakdowns/audits/transactions/1", "/auth/me")) {
			anonymous.perform(get(path)).andExpect(status().isUnauthorized());
		}
		String body = json.writeValueAsString(row("01/01/2026", "x", 1, 1.0, "Cash", "Misc"));
		anonymous.perform(post("/expense/").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isUnauthorized());
		anonymous.perform(delete("/expense/1").with(csrf())).andExpect(status().isUnauthorized());
		assertThat(expenses.count()).isZero();
	}

	@Test
	void writesWithoutCsrfTokenAreRefused() throws Exception {
		MockMvc noCsrf = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity())
				.defaultRequest(get("/").with(TestUsers.as(alice))).build();
		String body = json.writeValueAsString(row("01/01/2026", "x", 1, 1.0, "Cash", "Misc"));
		noCsrf.perform(post("/expense/").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isForbidden());
		noCsrf.perform(delete("/expense/1")).andExpect(status().isForbidden());
		noCsrf.perform(get("/expense/")).andExpect(status().isNoContent());
		assertThat(expenses.count()).isZero();
	}

	@Test
	void securityHeadersAreSet() throws Exception {
		asAlice.perform(get("/expense/"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
						.string("X-Content-Type-Options", "nosniff"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
						.string("X-Frame-Options", "DENY"))
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
						.string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"));
	}
}
