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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.weasis.dicom.registration.api.RegistrationResult;

class RigidMatrixTest {
  // 90 degrees about Z, then translation (10, 20, 30).
  private static final double[] FIXED_TO_MOVING = {
    0, -1, 0, 10, 1, 0, 0, 20, 0, 0, 1, 30, 0, 0, 0, 1
  };

  private static double[] multiply(double[] a, double[] b) {
    double[] out = new double[16];
    for (int r = 0; r < 4; r++) {
      for (int c = 0; c < 4; c++) {
        double sum = 0;
        for (int k = 0; k < 4; k++) {
          sum += a[r * 4 + k] * b[k * 4 + c];
        }
        out[r * 4 + c] = sum;
      }
    }
    return out;
  }

  @Test
  void inverseTimesMatrixIsTheIdentity() {
    double[] inverse = SimpleItkRigidRegistrationService.invertRigidMatrix4x4(FIXED_TO_MOVING);
    double[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    assertArrayEquals(identity, multiply(inverse, FIXED_TO_MOVING), 1e-12);
    assertArrayEquals(identity, multiply(FIXED_TO_MOVING, inverse), 1e-12);
  }

  @Test
  void mappingAFixedPointThenBackRecoversIt() {
    double[] inverse = SimpleItkRigidRegistrationService.invertRigidMatrix4x4(FIXED_TO_MOVING);
    RegistrationResult forward =
        new RegistrationResult(FIXED_TO_MOVING, inverse, 0, 0, "", "f", "m", "ff", "mf");
    RegistrationResult backward =
        new RegistrationResult(inverse, FIXED_TO_MOVING, 0, 0, "", "m", "f", "mf", "ff");
    double[] moving = forward.mapFixedPointToMovingLps(1, 2, 3);
    // (1, 2, 3) -> (-2 + 10, 1 + 20, 3 + 30)
    assertArrayEquals(new double[] {8, 21, 33}, moving, 1e-12);
    double[] back = backward.mapFixedPointToMovingLps(moving[0], moving[1], moving[2]);
    assertArrayEquals(new double[] {1, 2, 3}, back, 1e-12);
  }

  @Test
  void resultReturnsDefensiveCopies() {
    RegistrationResult r =
        new RegistrationResult(FIXED_TO_MOVING, FIXED_TO_MOVING, 0, 0, "", "f", "m", "ff", "mf");
    r.fixedToMovingLps4x4()[3] = 99;
    assertEquals(10, r.fixedToMovingLps4x4()[3]);
  }
}
