/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class VolumeScrollStepTest {

  @Test
  void thickSlicesOnFineGridMoveSeveralVoxels() {
    assertEquals(1.0 / 0.45, Volume.scrollStep(1.0, 0.45), 1e-9);
  }

  @Test
  void neverLessThanOneVoxel() {
    assertEquals(1.0, Volume.scrollStep(0.4, 0.5), 0.0);
  }

  @Test
  void invalidSpacingFallsBackToOneVoxel() {
    assertEquals(1.0, Volume.scrollStep(Double.NaN, 0.5), 0.0);
    assertEquals(1.0, Volume.scrollStep(1.0, 0.0), 0.0);
  }
}
