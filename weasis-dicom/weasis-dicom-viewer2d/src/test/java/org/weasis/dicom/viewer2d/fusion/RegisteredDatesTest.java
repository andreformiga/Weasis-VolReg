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

import java.time.LocalDate;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class RegisteredDatesTest {

  private static RegisteredDates.Exam exam(String date, String time) {
    return new RegisteredDates.Exam(
        LocalDate.parse(date), time == null ? null : LocalTime.parse(time));
  }

  @Test
  void olderExamGivesNegativeDaysAndHours() {
    var fixed = exam("2026-12-22", "03:26:48");
    var moving = exam("2026-12-14", "16:00:00");
    assertEquals("-7 days 11 hours", RegisteredDates.offset(fixed, moving));
  }

  @Test
  void newerExamGivesPositiveOffset() {
    assertEquals(
        "+1 day 2 hours",
        RegisteredDates.offset(exam("2025-01-01", "08:00:00"), exam("2025-01-02", "10:30:00")));
    assertEquals(
        "+5 hours",
        RegisteredDates.offset(exam("2025-01-01", "08:00:00"), exam("2025-01-01", "13:10:00")));
  }

  @Test
  void withoutBothTimesOnlyDaysAreGiven() {
    assertEquals(
        "-291 days",
        RegisteredDates.offset(exam("2025-03-12", "10:00:00"), exam("2024-05-25", null)));
    assertEquals(
        "+0 days", RegisteredDates.offset(exam("2025-03-12", null), exam("2025-03-12", null)));
  }

  @Test
  void examTextUsesDayFirstFormat() {
    assertEquals("22/12/2026 03:26:48", exam("2026-12-22", "03:26:48").text());
    assertEquals("22/12/2026", exam("2026-12-22", null).text());
  }
}
