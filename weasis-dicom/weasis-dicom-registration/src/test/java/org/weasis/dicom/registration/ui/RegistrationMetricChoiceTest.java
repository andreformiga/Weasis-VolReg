/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RegistrationMetricChoiceTest {

  @Test
  void mean_squares_only_between_two_ct_series() {
    assertTrue(RegistrationTool.usesMeanSquares("CT", "CT"));
    assertFalse(RegistrationTool.usesMeanSquares("CT", "MR"));
    assertFalse(RegistrationTool.usesMeanSquares("MR", "MR"));
    assertFalse(RegistrationTool.usesMeanSquares("PT", "PT"));
    assertFalse(RegistrationTool.usesMeanSquares(null, null));
  }

  @Test
  void head_mask_only_when_the_fixed_series_is_ct() {
    assertTrue(RegistrationTool.usesHeadMask("CT"));
    assertFalse(RegistrationTool.usesHeadMask("MR"));
    assertFalse(RegistrationTool.usesHeadMask(null));
  }
}
