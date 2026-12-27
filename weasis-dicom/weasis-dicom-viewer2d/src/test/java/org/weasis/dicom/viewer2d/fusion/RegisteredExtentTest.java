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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

class RegisteredExtentTest {

  private static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  private static final Vector3d Z = new Vector3d(0, 0, 1);

  @Test
  void a_moving_volume_longer_than_the_fixed_one_adds_slices_at_both_ends() {
    var points = List.of(new Vector3d(0, 0, -25), new Vector3d(0, 0, 130));
    var extent = RegisteredExtent.of(IDENTITY, points, new Vector3d(), Z, 5, 21);
    assertEquals(-5, extent.first());
    assertEquals(26, extent.last());
    assertEquals(32, extent.count());
  }

  @Test
  void a_shorter_moving_volume_keeps_the_whole_fixed_stack() {
    var points = List.of(new Vector3d(0, 0, 10), new Vector3d(0, 0, 40));
    var extent = RegisteredExtent.of(IDENTITY, points, new Vector3d(), Z, 5, 21);
    assertEquals(0, extent.first());
    assertEquals(20, extent.last());
  }

  @Test
  void the_transform_maps_fixed_to_moving_so_the_points_go_back() {
    // moving = fixed + 30 mm along Z: a moving point at z=30 lies at z=0 in the fixed space
    double[] shift = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 30, 0, 0, 0, 1};
    var points = List.of(new Vector3d(0, 0, 30), new Vector3d(0, 0, 230));
    var extent = RegisteredExtent.of(shift, points, new Vector3d(), Z, 5, 21);
    assertEquals(0, extent.first());
    assertEquals(40, extent.last());
  }

  @Test
  void a_descending_stack_extends_the_same_way() {
    var points = List.of(new Vector3d(0, 0, 10), new Vector3d(0, 0, -130));
    var extent = RegisteredExtent.of(IDENTITY, points, new Vector3d(), Z, -5, 21);
    assertEquals(-2, extent.first());
    assertEquals(26, extent.last());
  }
}
