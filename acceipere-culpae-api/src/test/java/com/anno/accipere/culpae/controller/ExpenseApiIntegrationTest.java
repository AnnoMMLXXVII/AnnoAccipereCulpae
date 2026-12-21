package com.anno.accipere.culpae.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.anno.accipere.culpae.model.Breakdown;
import com.anno.accipere.culpae.model.Transaction;
import com.anno.accipere.culpae.respository.AllAudits;
import com.anno.accipere.culpae.respository.AllBreakdowns;
import com.anno.accipere.culpae.respository.AllExpenses;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.testsupport.TestUsers;
import org.springframework.web.context.WebApplicationContext;
import com.anno.accipere.culpae.utils.BreakdownsUtility;
import com.anno.accipere.culpae.constants.BREAKDOWN_TYPES;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * End-to-end checks of the CRUD API against an in-memory database. After every
 * write, the stored breakdowns are compared with breakdowns recomputed from
 * scratch from the transactions, so totals can never drift.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class ExpenseApiIntegrationTest {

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

	// ---------- helpers ----------

	static Map<String, Object> row(String date, String desc, Object qty, Object price, String source, String category) {
		Map<String, Object> m = new HashMap<>();
		if (date != null) m.put("date", date);
		if (desc != null) m.put("description", desc);
		if (qty != null) m.put("quantity", qty);
		if (price != null) m.put("price", price);
		if (source != null) m.put("source", source);
		if (category != null) m.put("category", category);
		return m;
	}

	static Map<String, Object> water() { return row("01/01/2025", "WF Water", 3, 4.99, "Chase", "Grocery"); }
	static Map<String, Object> soy() { return row("01/02/2025", "Silk Soy", 1, 6.99, "Chase", "Grocery"); }
	static Map<String, Object> gas() { return row("01/03/2025", "Cumberland Farms", 1, 38.00, "Discover", "Gas"); }

	MvcResult postOne(Object body) throws Exception {
		return mvc.perform(post("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
				.andReturn();
	}

	MvcResult patchMany(Object body) throws Exception {
		return mvc.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)))
				.andReturn();
	}

	JsonNode body(MvcResult r) throws Exception {
		return json.readTree(r.getResponse().getContentAsString());
	}

	/** Stored breakdowns must equal breakdowns recomputed from all transactions. */
	void assertBreakdownsConsistent() {
		Map<String, BigDecimal> expectedTotal = new HashMap<>();
		Map<String, Integer> expectedOcc = new HashMap<>();
		for (Transaction t : expenses.findAll()) {
			for (BREAKDOWN_TYPES type : BREAKDOWN_TYPES.values()) {
				String k = type + "|" + BreakdownsUtility.builderBreakdownKey(t, type).toLowerCase();
				expectedTotal.merge(k, t.getAmount(), BigDecimal::add);
				expectedOcc.merge(k, t.getQuantity(), Integer::sum);
			}
		}
		Map<String, BigDecimal> actualTotal = new HashMap<>();
		Map<String, Integer> actualOcc = new HashMap<>();
		for (Breakdown b : breakdowns.findAll()) {
			String k = b.getType() + "|" + b.getKey().toLowerCase();
			actualTotal.put(k, b.getTotal().stripTrailingZeros());
			actualOcc.put(k, b.getOccurrence());
		}
		expectedTotal.replaceAll((k, v) -> v.stripTrailingZeros());
		assertThat(actualOcc).isEqualTo(expectedOcc);
		assertThat(actualTotal).isEqualTo(expectedTotal);
	}

	// ---------- create / read ----------

	@Test
	void createComputesAmountAndDefaultsQuantityToOne() throws Exception {
		Map<String, Object> r = row("01/05/2025", "Coffee", null, 4.50, "Cash", "Food");
		MvcResult res = postOne(r);
		assertThat(res.getResponse().getStatus()).isEqualTo(201);
		JsonNode saved = body(res).get(0);
		assertThat(saved.get("quantity").asInt()).isEqualTo(1);
		assertThat(saved.get("amount").decimalValue()).isEqualByComparingTo("4.50");

		long id = saved.get("transactionId").asLong();
		mvc.perform(get("/expense/" + id)).andExpect(status().isOk())
				.andExpect(jsonPath("$.description").value("Coffee"));
		assertBreakdownsConsistent();
	}

	@Test
	void clientCannotSetAmount() throws Exception {
		Map<String, Object> r = water();
		r.put("amount", 999.99);
		JsonNode saved = body(postOne(r)).get(0);
		assertThat(saved.get("amount").decimalValue()).isEqualByComparingTo("14.97");
	}

	@Test
	void amountIsUnitPriceTimesQuantityWithNoTax() throws Exception {
		// Tax was removed from the model: a client sending tax fields gets them ignored,
		// and Amount is exactly Unit Price x Quantity.
		Map<String, Object> r = water();
		r.put("isTaxed", true);
		r.put("taxed", true);
		r.put("taxAmount", 5.00);
		MvcResult res = postOne(r);
		assertThat(res.getResponse().getStatus()).isEqualTo(201);
		JsonNode saved = body(res).get(0);
		assertThat(saved.get("amount").decimalValue()).isEqualByComparingTo("14.97");
		assertThat(saved.has("isTaxed")).isFalse();
		assertThat(saved.has("taxAmount")).isFalse();
		assertThat(saved.has("taxUnit")).isFalse();
		assertBreakdownsConsistent();
	}

	@Test
	void sampleDataImportsCleanlyAndMatchesItsAmountColumn() throws Exception {
		// The bundled sample JSON has no tax fields and imports in one request.
		byte[] sample = getClass().getResourceAsStream("/static/sampleData.json").readAllBytes();
		MvcResult res = mvc.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(sample)).andReturn();
		assertThat(res.getResponse().getStatus()).isEqualTo(201);
		JsonNode rows = json.readTree(sample);
		assertThat(rows.toString()).doesNotContain("taxed").doesNotContain("taxAmount");
		assertThat(expenses.count()).isEqualTo(rows.size());

		// Every Amount in the sample CSV equals Unit Price x Quantity.
		String csv = new String(getClass().getResourceAsStream("/static/sampleData.csv").readAllBytes());
		String[] lines = csv.split("\\R");
		assertThat(lines[0]).isEqualTo("Date|Description|Quantity|Unit Price|Source|Category|Amount");
		for (int i = 1; i < lines.length; i++) {
			String[] c = lines[i].split("\\|");
			BigDecimal qty = new BigDecimal(c[2]);
			BigDecimal price = new BigDecimal(c[3].replace("$", "").replace(",", ""));
			BigDecimal amount = new BigDecimal(c[6].replace("$", "").replace(",", ""));
			assertThat(amount).as("CSV line %d", i + 1).isEqualByComparingTo(qty.multiply(price));
		}
		assertBreakdownsConsistent();
	}

	@Test
	void amountWithUnevenAverageDoesNotFail() throws Exception {
		// 3 x 3.33 = 9.99, average 3.33; and 10.00 / 3 previously threw ArithmeticException
		assertThat(postOne(row("01/05/2025", "Pens", 3, 3.33, "Cash", "Office")).getResponse().getStatus()).isEqualTo(201);
		assertThat(postOne(row("01/05/2025", "Pens", 3, 3.34, "Cash", "Office")).getResponse().getStatus())
				.isEqualTo(201);
		assertBreakdownsConsistent();
	}

	@Test
	void missingIdIs404() throws Exception {
		mvc.perform(get("/expense/987654")).andExpect(status().isNotFound());
		mvc.perform(put("/expense/987654").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(water())))
				.andExpect(status().isNotFound());
		mvc.perform(delete("/expense/987654")).andExpect(status().isNotFound());
	}

	// ---------- validation ----------

	@Test
	void invalidRowsAreRejectedWithFieldErrors() throws Exception {
		List<Map<String, Object>> bad = List.of(
				row("01/01/2025", "x".repeat(251), 1, 1.00, "Cash", "Food"),
				row("01/01/2025", "ok", 0, 1.00, "Cash", "Food"),
				row("01/01/2025", "ok", 1, -1.00, "Cash", "Food"),
				row("01/01/2025", "ok", 1, 1.234, "Cash", "Food"),
				row("02/30/2025", "ok", 1, 1.00, "Cash", "Food"),
				row("2025-01-01", "ok", 1, 1.00, "Cash", "Food"),
				row("01/01/2025", "ok", 1, 1.00, " ", "Food"),
				row("01/01/2025", "ok", 1, 1.00, "Cash", null),
				row("01/01/2025", "ok", 1, null, "Cash", "Food"));
		List<String> expectedField = List.of("description", "quantity", "price", "price", "date", "date", "source",
				"category", "price");
		for (int i = 0; i < bad.size(); i++) {
			MvcResult res = postOne(bad.get(i));
			assertThat(res.getResponse().getStatus()).as("row %d", i).isEqualTo(400);
			assertThat(body(res).get("details").get(0).get("field").asText()).as("row %d", i).isEqualTo(expectedField.get(i));
		}
		assertThat(expenses.count()).isZero();
	}

	@Test
	void fractionalQuantityIsRejectedNotTruncated() throws Exception {
		MvcResult res = postOne(row("01/01/2025", "ok", 1.5, 1.00, "Cash", "Food"));
		assertThat(res.getResponse().getStatus()).isEqualTo(400);
		assertThat(expenses.count()).isZero();
	}

	@Test
	void malformedJsonLeaksNoInternals() throws Exception {
		MvcResult res = mvc.perform(post("/expense/").contentType(MediaType.APPLICATION_JSON).content("{\"date\":")).andReturn();
		assertThat(res.getResponse().getStatus()).isEqualTo(400);
		String text = res.getResponse().getContentAsString();
		assertThat(text).doesNotContain("Exception").doesNotContain("jackson").doesNotContain("at com.");
	}

	@Test
	void bulkWithOneBadRowSavesNothingAndNamesTheRow() throws Exception {
		Map<String, Object> bad = row("13/01/2025", "ok", 1, 1.00, "Cash", "Food");
		MvcResult res = patchMany(List.of(water(), bad, soy()));
		assertThat(res.getResponse().getStatus()).isEqualTo(400);
		JsonNode d = body(res).get("details").get(0);
		assertThat(d.get("row").asInt()).isEqualTo(1);
		assertThat(d.get("field").asText()).isEqualTo("date");
		assertThat(expenses.count()).isZero();
	}

	@Test
	void bulkRowLimitAndEmptyBodyAreRejected() throws Exception {
		List<Map<String, Object>> tooMany = new ArrayList<>();
		for (int i = 0; i < TransactionRequestValidator.MAX_ROWS + 1; i++) tooMany.add(water());
		assertThat(patchMany(tooMany).getResponse().getStatus()).isEqualTo(400);
		assertThat(patchMany(List.of()).getResponse().getStatus()).isEqualTo(400);
		assertThat(expenses.count()).isZero();
	}

	// ---------- CSV import (bulk) ----------

	@Test
	void reimportSkipsRowsAlreadyStoredButKeepsRealDuplicates() throws Exception {
		// Same purchase twice in one file is two real purchases.
		List<Map<String, Object>> file = List.of(water(), water(), soy());
		MvcResult first = patchMany(file);
		assertThat(first.getResponse().getStatus()).isEqualTo(201);
		assertThat(first.getResponse().getHeader(ExpenseController.SKIPPED_HEADER)).isEqualTo("0");
		assertThat(expenses.count()).isEqualTo(3);

		// Importing the same file again adds nothing.
		MvcResult again = patchMany(file);
		assertThat(again.getResponse().getStatus()).isEqualTo(204);
		assertThat(again.getResponse().getHeader(ExpenseController.SKIPPED_HEADER)).isEqualTo("3");
		assertThat(expenses.count()).isEqualTo(3);

		// A longer file only fills in the gap. Case and trailing zeros don't matter.
		Map<String, Object> soyDifferentCase = row("01/02/2025", "SILK SOY ", 1, 6.990, "chase", "grocery");
		MvcResult longer = patchMany(List.of(water(), water(), soyDifferentCase, gas()));
		assertThat(longer.getResponse().getStatus()).isEqualTo(201);
		assertThat(longer.getResponse().getHeader(ExpenseController.SKIPPED_HEADER)).isEqualTo("3");
		assertThat(body(longer)).hasSize(1);
		assertThat(expenses.count()).isEqualTo(4);
		assertBreakdownsConsistent();
	}

	@Test
	void bulkImportCountsEveryRowInTotals() throws Exception {
		patchMany(List.of(water(), soy(), gas()));
		Breakdown grocery = breakdowns.findAll().stream()
				.filter(b -> b.getType() == BREAKDOWN_TYPES.CATEGORY && b.getKey().equals("Grocery")).findFirst().orElseThrow();
		// 3 x 4.99 + 1 x 6.99
		assertThat(grocery.getTotal()).isEqualByComparingTo("21.96");
		assertThat(grocery.getOccurrence()).isEqualTo(4);
		assertBreakdownsConsistent();
	}

	@Test
	void sameTextInDifferentColumnsDoesNotCollide() throws Exception {
		// From the sample data: "Rent" is both a description and a category.
		patchMany(List.of(row("01/01/2025", "Rent", 1, 1200.00, "Chase", "Rent")));
		assertThat(breakdowns.findAll()).filteredOn(b -> b.getKey().equals("Rent")).hasSize(2);
		assertBreakdownsConsistent();
	}

	// ---------- update / delete ----------

	@Test
	void updateMovesTotalsBetweenBreakdowns() throws Exception {
		JsonNode saved = body(patchMany(List.of(water(), soy(), gas())));
		long waterId = saved.get(0).get("transactionId").asLong();

		Map<String, Object> edited = row("02/01/2025", "WF Water", 2, 5.49, "Discover", "Drinks");
		mvc.perform(put("/expense/" + waterId).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(edited)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amount").value(10.98))
				.andExpect(jsonPath("$.category").value("Drinks"));
		assertBreakdownsConsistent();

		// Invalid edit is rejected and changes nothing.
		Map<String, Object> bad = row("02/01/2025", "WF Water", 0, 5.49, "Discover", "Drinks");
		mvc.perform(put("/expense/" + waterId).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(bad)))
				.andExpect(status().isBadRequest());
		assertBreakdownsConsistent();
	}

	@Test
	void deleteRemovesRowAndReversesTotals() throws Exception {
		JsonNode saved = body(patchMany(List.of(water(), soy(), gas())));
		long gasId = saved.get(2).get("transactionId").asLong();
		long soyId = saved.get(1).get("transactionId").asLong();

		mvc.perform(delete("/expense/" + gasId)).andExpect(status().isNoContent());
		mvc.perform(get("/expense/" + gasId)).andExpect(status().isNotFound());
		// "Gas" and "Discover" had one transaction each, so those breakdown rows are gone.
		assertThat(breakdowns.findAll()).noneMatch(b -> b.getKey().equals("Gas") || b.getKey().equals("Discover"));
		assertBreakdownsConsistent();

		mvc.perform(delete("/expense/" + soyId)).andExpect(status().isNoContent());
		assertBreakdownsConsistent();
		assertThat(audits.findAll()).anyMatch(a -> a.getAction().name().equals("DELETE"));
	}

	@Test
	void corsPreflightAllowsDeleteFromUiOrigin() throws Exception {
		mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options("/expense/1")
				.header("Origin", "http://localhost:4200").header("Access-Control-Request-Method", "DELETE"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:4200"));
	}
}
