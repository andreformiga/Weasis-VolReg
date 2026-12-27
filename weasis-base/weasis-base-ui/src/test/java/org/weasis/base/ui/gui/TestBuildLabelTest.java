/*
 * Copyright (c) 2009-2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.base.ui.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TestBuildLabelTest {

  @Test
  void a_release_build_has_no_suffix() {
    assertEquals("", TestBuildLabel.suffix(null, null));
    assertEquals("", TestBuildLabel.suffix(" ", "26/12"));
  }

  @Test
  void a_test_build_shows_its_number_and_date() {
    assertEquals(" — Test build 12, 26/12", TestBuildLabel.suffix("12", "26/12"));
    assertEquals(" — Test build 12, ", TestBuildLabel.suffix("12", null));
  }
}
