/*
 * Copyright 2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.springframework.samples.petclinic.visits;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Read committed rows after the request, without an enclosing test transaction. */
@SpringBootTest
@AutoConfigureMockMvc
class BookingRequestTests {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	private static Stream<String> routes() {
		return Stream.of("", "/layered", "/clean", "/onion").map(prefix -> prefix + "/owners/1/pets/1/visits/new");
	}

	@ParameterizedTest
	@MethodSource("routes")
	void storesTomorrowAndDistinguishesOmittedFromEmpty(String route) throws Exception {
		LocalDate tomorrow = LocalDate.now().plusDays(1);
		boolean original = route.startsWith("/owners/");
		checkDate(route, tomorrow.toString(), true, tomorrow);
		checkDate(route, null, original, tomorrow);
		checkDate(route, "", original, null);
	}

	private void checkDate(String route, String date, boolean accepted, LocalDate expected) throws Exception {
		String marker = UUID.randomUUID().toString();
		var request = post(route).param("description", marker);
		if (date != null) {
			request.param("date", date);
		}
		try {
			var response = mvc.perform(request);
			if (accepted) {
				response.andExpect(redirectedUrl("/owners/1"));
			}
			else {
				response.andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("visit", "date"));
			}
			var rows = jdbc.query("select pet_id, visit_date from visits where description = ?", (rs, i) -> {
				assertThat(rs.getInt("pet_id")).isEqualTo(1);
				return rs.getObject("visit_date", LocalDate.class);
			}, marker);
			if (accepted) {
				assertThat(rows).containsExactly(expected);
			}
			else {
				assertThat(rows).isEmpty();
			}
		}
		finally {
			jdbc.update("delete from visits where description = ?", marker);
		}
	}

	@ParameterizedTest
	@MethodSource("routes")
	void rejectsInvalidDates(String route) throws Exception {
		checkDate(route, LocalDate.now().toString(), false, null);
		checkDate(route, LocalDate.now().minusDays(1).toString(), false, null);
		checkDate(route, "not-a-date", false, null);
	}

	@ParameterizedTest
	@MethodSource("routes")
	void rejectsBlankAndOversizedDescriptions(String route) throws Exception {
		for (String description : new String[] { "", "x".repeat(256) }) {
			mvc.perform(
					post(route).param("date", LocalDate.now().plusDays(1).toString()).param("description", description))
				.andExpect(status().isOk())
				.andExpect(model().attributeHasFieldErrors("visit", "description"));
		}
	}

	@ParameterizedTest
	@MethodSource("routes")
	void rejectsMismatchedOrUnknownRecords(String route) {
		for (String pair : new String[] { "1/pets/2", "1/pets/999", "999/pets/1" }) {
			String path = route.replace("1/pets/1", pair);
			String marker = UUID.randomUUID().toString();
			assertThatThrownBy(() -> mvc
				.perform(post(path).param("date", LocalDate.now().plusDays(1).toString()).param("description", marker)))
				.hasRootCauseInstanceOf(IllegalArgumentException.class);
			assertThat(jdbc.queryForObject("select count(*) from visits where description = ?", Integer.class, marker))
				.isZero();
		}
	}

}
