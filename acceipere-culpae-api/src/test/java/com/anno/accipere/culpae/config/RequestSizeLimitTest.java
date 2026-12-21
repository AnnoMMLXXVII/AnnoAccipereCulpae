package com.anno.accipere.culpae.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.WebApplicationContext;

import com.anno.accipere.culpae.respository.AllExpenses;
import com.anno.accipere.culpae.respository.AppUserRepository;
import com.anno.accipere.culpae.testsupport.TestUsers;

@SpringBootTest(properties = "app.request.max-body-bytes=1000")
@ActiveProfiles("h2")
class RequestSizeLimitTest {

	@Autowired WebApplicationContext context;
	@Autowired AppUserRepository users;
	@Autowired AllExpenses expenses;
	@Autowired org.springframework.boot.web.servlet.FilterRegistrationBean<RequestSizeLimitFilter> sizeFilter;

	MockMvc mvc;

	@BeforeEach
	void setUp() {
		expenses.deleteAll();
		users.deleteAll();
		mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup(context)
				.addFilters(sizeFilter.getFilter())
				.apply(org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity())
				.defaultRequest(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/")
						.with(TestUsers.as(TestUsers.create(users, "big@example.test")))
						.with(org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf()))
				.build();
	}

	@Test
	void oversizedBodyIsRefused() throws Exception {
		String big = "[" + "{\"description\":\"" + "x".repeat(2000) + "\"}" + "]";
		mvc.perform(patch("/expense/").contentType(MediaType.APPLICATION_JSON).content(big))
				.andExpect(status().isPayloadTooLarge());
		assertThat(expenses.count()).isZero();
	}

	@Test
	void undeclaredLengthIsCountedWhileReading() throws Exception {
		RequestSizeLimitFilter filter = new RequestSizeLimitFilter(10);
		MockHttpServletRequest req = new MockHttpServletRequest("POST", "/expense/") {
			@Override
			public long getContentLengthLong() {
				return -1; // chunked: no length declared
			}
		};
		req.setContent("0123456789ABCDEF".getBytes());
		MockHttpServletResponse res = new MockHttpServletResponse();
		boolean[] threw = { false };
		filter.doFilter(req, res, (r, s) -> {
			try {
				r.getInputStream().readAllBytes();
			} catch (RequestSizeLimitFilter.TooLargeException e) {
				threw[0] = true;
			}
		});
		assertThat(threw[0]).isTrue();
	}
}
