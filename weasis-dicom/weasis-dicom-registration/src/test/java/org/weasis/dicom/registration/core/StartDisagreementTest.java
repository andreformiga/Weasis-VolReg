/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class StartDisagreementTest {

  private static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  private static final double[][] POINTS = {{0, 0, 0}, {10, 0, 0}, {0, 20, 0}};

  @Test
  void identical_matrices_do_not_disagree() {
    assertEquals(
        0.0, SimpleItkRigidRegistrationService.maxDisplacementMm(POINTS, IDENTITY, IDENTITY));
  }

  @Test
  void a_translation_difference_is_the_displacement() {
    double[] shifted = IDENTITY.clone();
    shifted[3] = 3;
    shifted[7] = 4;
    assertEquals(
        5.0, SimpleItkRigidRegistrationService.maxDisplacementMm(POINTS, IDENTITY, shifted), 1e-9);
  }

  @Test
  void a_rotation_moves_far_points_more() {
    double[] quarterTurnZ = {0, -1, 0, 0, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    // The point (0, 20, 0) goes to (-20, 0, 0): distance sqrt(20^2 + 20^2).
    assertEquals(
        Math.sqrt(800),
        SimpleItkRigidRegistrationService.maxDisplacementMm(POINTS, IDENTITY, quarterTurnZ),
        1e-9);
  }
}
