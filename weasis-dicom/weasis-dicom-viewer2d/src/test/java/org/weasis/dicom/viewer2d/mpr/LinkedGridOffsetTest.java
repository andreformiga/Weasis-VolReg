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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

class LinkedGridOffsetTest {

  private static final Vector3d RATIO = new Vector3d(1, 1, 2.5);

  @Test
  void the_same_voxel_of_equal_volumes_has_no_offset() {
    Vector3d size = new Vector3d(100, 80, 40);
    Vector3d voxel = new Vector3d(10, 20, 5);
    assertEquals(
        LinkedGrid.centerOfVoxel(voxel, RATIO, size, 160),
        LinkedGrid.centerOfVoxel(voxel, RATIO, size, 160));
  }

  @Test
  void a_larger_volume_holding_the_same_point_shifts_the_center_by_a_constant() {
    Vector3d small = new Vector3d(100, 80, 40);
    Vector3d large = new Vector3d(140, 100, 60);
    // the large volume starts 20, 10 and 8 voxels before the small one
    Vector3d shift = new Vector3d(20, 10, 8);
    Vector3d offsetA = null;
    for (Vector3d voxel : new Vector3d[] {new Vector3d(0, 0, 0), new Vector3d(60, 33, 17)}) {
      Vector3d inSmall = LinkedGrid.centerOfVoxel(voxel, RATIO, small, 160);
      Vector3d inLarge =
          LinkedGrid.centerOfVoxel(new Vector3d(voxel).add(shift), RATIO, large, 200);
      Vector3d offset = inLarge.sub(inSmall);
      if (offsetA == null) {
        offsetA = offset;
      }
      assertEquals(offsetA.x, offset.x, 1e-9);
      assertEquals(offsetA.y, offset.y, 1e-9);
      assertEquals(offsetA.z, offset.z, 1e-9);
    }
    assertEquals(20 + 20 - 20, offsetA.x, 1e-9);
  }

  @Test
  void a_difference_of_the_voxel_step_beyond_the_tolerance_is_not_linked() {
    assertFalse(LinkedGrid.similar(new Vector3d(1, 1, 1), new Vector3d(1, 1, 1.001)));
    assertTrue(LinkedGrid.similar(new Vector3d(1, 1, 1), new Vector3d(1, 1, 1.00001)));
  }

  @Test
  void a_patient_point_stays_at_the_same_place_on_the_screen_after_the_pan_shift() {
    Vector3d small = new Vector3d(100, 80, 40);
    Vector3d large = new Vector3d(140, 100, 60);
    Vector3d shift = new Vector3d(20, 10, 8);
    Vector3d voxel = new Vector3d(37, 21, 11);
    Vector3d inSmall = LinkedGrid.centerOfVoxel(voxel, RATIO, small, 160);
    Vector3d inLarge = LinkedGrid.centerOfVoxel(new Vector3d(voxel).add(shift), RATIO, large, 200);
    Vector3d gridOffset = new Vector3d(inLarge).sub(inSmall);
    Vector3d pan = LinkedGrid.panShift(gridOffset, 160, 200);
    // The screen position of a point is its place in the image, from the image center, minus the
    // pan
    double panA = 12.5;
    double screenA = inSmall.x - 160 / 2.0 - panA;
    double screenB = inLarge.x - 200 / 2.0 - (panA + pan.x);
    assertEquals(screenA, screenB, 1e-9);
    assertEquals(inSmall.y - 80 - (0), inLarge.y - 100 - pan.y, 1e-9);
  }
}
