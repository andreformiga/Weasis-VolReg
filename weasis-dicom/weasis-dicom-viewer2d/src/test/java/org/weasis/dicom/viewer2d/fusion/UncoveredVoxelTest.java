/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.fusion;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class UncoveredVoxelTest {

  @Test
  void values_of_the_volume_are_samples() {
    assertTrue(FusionVolumeResampler.isSample(-1024));
    assertTrue(FusionVolumeResampler.isSample(65535.0));
    assertTrue(FusionVolumeResampler.isSample(2.5e9));
  }

  @Test
  void outside_the_volume_and_uncovered_voxels_are_not_samples() {
    assertFalse(FusionVolumeResampler.isSample(Double.NaN));
    assertFalse(FusionVolumeResampler.isSample(Float.MAX_VALUE));
    assertFalse(FusionVolumeResampler.isSample(-Float.MAX_VALUE));
    // A blend of an uncovered voxel with a real one stays enormous
    assertFalse(FusionVolumeResampler.isSample(0.3 * Float.MAX_VALUE + 0.7 * 40));
  }
}
