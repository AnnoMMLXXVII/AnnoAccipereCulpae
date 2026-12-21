package com.anno.accipere.culpae.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.anno.accipere.culpae.respository.AllAudits;
import com.anno.accipere.culpae.respository.AllBreakdowns;
import com.anno.accipere.culpae.respository.AllExpenses;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.testsupport.TestUsers;
import org.springframework.web.context.WebApplicationContext;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.persistence.EntityManagerFactory;

/**
 * Guards against writes that get slower as the data grows. A single create,
 * edit or delete must load only the handful of breakdown rows it touches, no
 * matter how many transactions and breakdowns already exist. Counted with
 * Hibernate statistics, so the test does not depend on machine speed.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class WriteCostTest {

	MockMvc mvc;
	@Autowired WebApplicationContext context;
	@Autowired AppUserRepository users;
	@Autowired ObjectMapper json;
	@Autowired EntityManagerFactory emf;
	@Autowired AllExpenses expenses;
	@Autowired AllBreakdowns breakdowns;
	@Autowired AllAudits audits;

	Statistics stats;

	@BeforeEach
	void setUp() {
		audits.deleteAll();
		breakdowns.deleteAll();
		expenses.deleteAll();
		users.deleteAll();
		mvc = TestUsers.mvcAs(context, TestUsers.create(users, "owner@example.test"));
		stats = emf.unwrap(SessionFactory.class).getStatistics();
	}

	static Map<String, Object> row(int i) {
		Map<String, Object> m = new HashMap<>();
		m.put("date", String.format("%02d/%02d/2026", 1 + i % 12, 1 + i % 28));
		m.put("description", "Store " + i); // unique: one breakdown row per transaction
		m.put("quantity", 1 + i % 3);
		m.put("price", 1.25 + i);
		m.put("source", i % 2 == 0 ? "Chase" : "Cash");
		m.put("category", "Cat " + (i % 10));
		return m;
	}

	long entitiesLoadedBy(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req)
			throws Exception {
		stats.clear();
		mvc.perform(req).andReturn();
		return stats.getEntityLoadCount();
	}

	@Test
	void singleWritesLoadOnlyTheRowsTheyTouch() throws Exception {
		List<Map<String, Object>> seed = new ArrayList<>();
		for (int i = 0; i < 1000; i++) seed.add(row(i));
		mvc.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(seed)));
		assertThat(breakdowns.count()).isGreaterThan(1000);

		String body = json.writeValueAsString(row(5000));
		long create = entitiesLoadedBy(post("/expense/").contentType(MediaType.APPLICATION_JSON).content(body));
		long id = expenses.findAllByOrderByTransactionIdAsc().getLast().getTransactionId();
		long edit = entitiesLoadedBy(put("/expense/" + id).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(row(5001))));
		long remove = entitiesLoadedBy(delete("/expense/" + id));

		// At most 4 breakdown rows per side of the change, plus the transaction itself.
		assertThat(create).isLessThanOrEqualTo(4);
		assertThat(edit).isLessThanOrEqualTo(10);
		assertThat(remove).isLessThanOrEqualTo(5);
	}

	@Test
	void reimportOnlyLoadsRowsOnTheFilesDates() throws Exception {
		List<Map<String, Object>> seed = new ArrayList<>();
		for (int i = 0; i < 500; i++) seed.add(row(i));
		mvc.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(seed)));

		// A file with rows on one date only.
		List<Map<String, Object>> file = List.of(row(0), row(0));
		long loaded = entitiesLoadedBy(
				patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(file)));
		long onThatDate = expenses.findAll().stream().filter(t -> t.getDate().equals(row(0).get("date"))).count();
		assertThat(loaded).isLessThanOrEqualTo(onThatDate + 8);
		assertThat(loaded).isLessThan(500);
	}

}
