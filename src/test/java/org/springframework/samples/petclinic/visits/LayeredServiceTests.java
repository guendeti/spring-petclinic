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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import org.springframework.samples.petclinic.owner.OwnerRepository;
import org.springframework.samples.petclinic.owner.Visit;
import org.springframework.samples.petclinic.visits.layered.InvalidVisitDateException;
import org.springframework.samples.petclinic.visits.layered.VisitService;

class LayeredServiceTests {

	@Test
	void rejectsTodayBeforeReadingOwners() {
		OwnerRepository owners = mock(OwnerRepository.class);
		VisitService service = new VisitService(owners);
		Visit visit = new Visit();
		visit.setDate(LocalDate.now());

		assertThatThrownBy(() -> service.bookVisit(1, 1, visit)).isInstanceOf(InvalidVisitDateException.class);
		verifyNoInteractions(owners);
	}

}
