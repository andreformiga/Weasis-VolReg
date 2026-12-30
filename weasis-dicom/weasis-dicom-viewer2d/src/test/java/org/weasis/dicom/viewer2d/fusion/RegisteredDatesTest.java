/*
 * Copyright (c) 2025 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.fusion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class RegisteredDatesTest {

  @Test
  void movingBeforeFixedGivesNegativeDays() {
    var days = RegisteredDates.daysBetween(LocalDate.of(2025, 3, 12), LocalDate.of(2024, 5, 25));
    assertEquals(-291, days.getAsLong());
  }

  @Test
  void movingAfterFixedGivesPositiveDays() {
    var days = RegisteredDates.daysBetween(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 11));
    assertEquals(10, days.getAsLong());
  }

  @Test
  void missingDateGivesNoOffset() {
    assertTrue(RegisteredDates.daysBetween(null, LocalDate.of(2025, 1, 1)).isEmpty());
    assertTrue(RegisteredDates.daysBetween(LocalDate.of(2025, 1, 1), null).isEmpty());
  }

  @Test
  void formatKeepsTheSignAndPluralizes() {
    assertEquals("-291 days", RegisteredDates.format(-291));
    assertEquals("+1 day", RegisteredDates.format(1));
    assertEquals("+0 days", RegisteredDates.format(0));
  }
}
