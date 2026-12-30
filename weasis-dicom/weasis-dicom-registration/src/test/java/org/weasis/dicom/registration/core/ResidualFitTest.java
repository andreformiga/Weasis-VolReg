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
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class ResidualFitTest {

  private static final double[][] CENTERS = {
    {40, 40, 40}, {-40, 40, 40}, {40, -40, 40}, {-40, -40, 40},
    {40, 40, -40}, {-40, 40, -40}, {40, -40, -40}, {-40, -40, -40}
  };

  private static double[][] shifts(double scale, double[] common) {
    double[][] s = new double[CENTERS.length][3];
    for (int i = 0; i < s.length; i++) {
      for (int k = 0; k < 3; k++) {
        s[i][k] = scale * CENTERS[i][k] + common[k];
      }
    }
    return s;
  }

  @Test
  void recoversAScaleAndACommonShift() {
    var r = ResidualFit.fit(CENTERS, shifts(0.01, new double[] {0.2, -0.1, 0.3}));
    assertEquals(0.01, r.scale(), 1e-12);
    assertEquals(0.2, r.commonShift()[0], 1e-12);
    assertEquals(-0.1, r.commonShift()[1], 1e-12);
    assertEquals(0.3, r.commonShift()[2], 1e-12);
    assertEquals(0, r.rmsAfterScale(), 1e-12);
    assertEquals(0.01, r.axisScale()[2], 1e-12);
  }

  @Test
  void aSingleOutlierSectorLeavesAnUnexplainedSpread() {
    double[][] s = shifts(0, new double[] {0.1, 0, 0});
    s[0][0] += 1.5;
    var r = ResidualFit.fit(CENTERS, s);
    assertEquals(0, r.scale(), 0.01);
    assertEquals(1.5 * Math.sqrt(7.0 / 64.0), r.rmsAroundMean(), 1e-9);
    assertEquals(true, r.rmsAfterScale() > 0.4);
  }

  @Test
  void aPureShiftHasNoScale() {
    var r = ResidualFit.fit(CENTERS, shifts(0, new double[] {0.5, 0.5, 0.5}));
    assertEquals(0, r.scale(), 1e-12);
    assertEquals(0, r.rmsAroundMean(), 1e-12);
  }

  @Test
  void needsFourSectors() {
    assertThrows(
        IllegalArgumentException.class, () -> ResidualFit.fit(new double[3][3], new double[3][3]));
  }
}
