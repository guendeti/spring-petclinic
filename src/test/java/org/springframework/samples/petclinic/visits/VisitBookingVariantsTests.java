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

import java.time.LocalDate;
import java.util.List;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.samples.petclinic.owner.Visit;
import org.springframework.samples.petclinic.visits.clean.core.BookVisitUseCase;
import org.springframework.samples.petclinic.visits.layered.VisitService;
import org.springframework.samples.petclinic.visits.onion.application.VisitBookingService;
import org.springframework.transaction.annotation.Transactional;

/**
 * The same cases run against all three variants. In the sample data, Leo is pet 1 and
 * belongs to owner 1. Pet 2 belongs to owner 2.
 */
@SpringBootTest
@Transactional
class VisitBookingVariantsTests {

	@FunctionalInterface
	interface Booking {

		void book(int ownerId, int petId, LocalDate date, String description);

	}

	@Autowired
	private VisitService layered;

	@Autowired
	private BookVisitUseCase clean;

	@Autowired
	private VisitBookingService onion;

	@Autowired
	private EntityManager entities;

	@Autowired
	private JdbcTemplate jdbc;

	private Booking variant(String name) {
		return switch (name) {
			case "layered" -> (ownerId, petId, date, description) -> {
				Visit visit = new Visit();
				visit.setDate(date);
				visit.setDescription(description);
				layered.bookVisit(ownerId, petId, visit);
			};
			case "clean" -> clean::bookVisit;
			case "onion" -> onion::bookVisit;
			default -> throw new IllegalArgumentException(name);
		};
	}

	private record SavedVisit(int id, int petId, LocalDate date, String description) {
	}

	private List<SavedVisit> reloadVisits() {
		entities.flush();
		entities.clear();
		return jdbc.query("select id, pet_id, visit_date, description from visits",
				(rs, row) -> new SavedVisit(rs.getInt("id"), rs.getInt("pet_id"),
						rs.getObject("visit_date", LocalDate.class), rs.getString("description")));
	}

	private void assertRejected(String name, int ownerId, int petId, LocalDate date) {
		var before = reloadVisits();
		var failure = assertThatThrownBy(() -> variant(name).book(ownerId, petId, date, "Check-up"));
		if (date == null || !date.isAfter(LocalDate.now())) {
			failure.isExactlyInstanceOf(switch (name) {
				case "layered" -> org.springframework.samples.petclinic.visits.layered.InvalidVisitDateException.class;
				case "clean" -> org.springframework.samples.petclinic.visits.clean.core.InvalidVisitDateException.class;
				case "onion" ->
					org.springframework.samples.petclinic.visits.onion.domain.InvalidVisitDateException.class;
				default -> throw new AssertionError(name);
			});
		}
		else {
			failure.isExactlyInstanceOf(IllegalArgumentException.class);
		}
		assertThat(reloadVisits()).containsExactlyInAnyOrderElementsOf(before);
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void booksVisitForTomorrow(String name) {
		var before = reloadVisits();
		LocalDate tomorrow = LocalDate.now().plusDays(1);
		variant(name).book(1, 1, tomorrow, "Check-up");
		var after = reloadVisits();
		assertThat(after).containsAll(before).hasSize(before.size() + 1);
		assertThat(after).filteredOn(v -> !before.contains(v)).singleElement().satisfies(visit -> {
			assertThat(visit.petId()).isEqualTo(1);
			assertThat(visit.date()).isEqualTo(tomorrow);
			assertThat(visit.description()).isEqualTo("Check-up");
		});
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void rejectsVisitForToday(String name) {
		assertRejected(name, 1, 1, LocalDate.now());
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void rejectsVisitInThePast(String name) {
		assertRejected(name, 1, 1, LocalDate.now().minusDays(3));
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void rejectsVisitWithoutDate(String name) {
		assertRejected(name, 1, 1, null);
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void rejectsPetOfAnotherOwner(String name) {
		assertRejected(name, 1, 2, LocalDate.now().plusDays(1));
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void rejectsUnknownPet(String name) {
		assertRejected(name, 1, 999, LocalDate.now().plusDays(1));
	}

	@ParameterizedTest
	@ValueSource(strings = { "layered", "clean", "onion" })
	void rejectsUnknownOwner(String name) {
		assertRejected(name, 999, 1, LocalDate.now().plusDays(1));
	}

}
