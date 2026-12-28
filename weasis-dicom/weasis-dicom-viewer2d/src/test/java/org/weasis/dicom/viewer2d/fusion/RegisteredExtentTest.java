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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;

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

  private static GeometryOfSlice plane(int rows, int columns) {
    return new GeometryOfSlice(
        new Vector3d(1, 0, 0),
        new Vector3d(0, 1, 0),
        new Vector3d(),
        new Vector3d(1, 1, 5),
        5,
        new Vector3d(rows, columns, 1));
  }

  @Test
  void the_plane_grows_to_hold_the_moving_volume() {
    var points = List.of(new Vector3d(-10, -4, 0), new Vector3d(130, 70, 0));
    var padding = RegisteredExtent.Padding.of(IDENTITY, points, plane(60, 100));
    assertEquals(new RegisteredExtent.Padding(10, 4, 30, 10), padding);
  }

  @Test
  void a_moving_volume_inside_the_plane_adds_nothing() {
    var points = List.of(new Vector3d(5, 5, 0), new Vector3d(90, 50, 0));
    assertEquals(
        RegisteredExtent.Padding.NONE,
        RegisteredExtent.Padding.of(IDENTITY, points, plane(60, 100)));
  }

  @Test
  void the_size_of_a_slice_is_limited() {
    var points = List.of(new Vector3d(-5000, 0, 0), new Vector3d(5000, 0, 0));
    var p = RegisteredExtent.Padding.of(IDENTITY, points, plane(60, 100));
    assertEquals(RegisteredExtent.Padding.MAX_SIZE, 100 + p.left() + p.right());
  }

  @Test
  void the_step_is_the_median_distance_with_the_direction_of_the_stack() {
    assertEquals(
        0.38, RegisteredExtent.medianStep(new double[] {0.38, 0.3801, 0.38, 0.76, 0.38}), 1e-9);
    assertEquals(-1.2, RegisteredExtent.medianStep(new double[] {-1.2, -1.2, -2.4}), 1e-9);
  }

  /** The steps of a fixed series of uneven spacing around 0.38 mm. */
  private static double[] unevenSteps(int count) {
    double[] steps = new double[count];
    for (int i = 0; i < count; i++) {
      steps[i] = i % 10 < 7 ? 0.38 : 0.381;
    }
    return steps;
  }

  @Test
  void a_reconstruction_spaced_by_the_mean_was_refused_and_by_the_median_is_linked() {
    double[] fixed = unevenSteps(780);
    double fixedMedian = RegisteredExtent.medianStep(fixed);
    double mean = java.util.Arrays.stream(fixed).average().orElseThrow();
    // 300 extra slices at each end, as for a long moving series
    double[] withMean = new double[780 + 600];
    double[] withMedian = new double[780 + 600];
    System.arraycopy(fixed, 0, withMean, 300, 780);
    System.arraycopy(fixed, 0, withMedian, 300, 780);
    java.util.Arrays.fill(withMean, 0, 300, mean);
    java.util.Arrays.fill(withMean, 1080, 1380, mean);
    java.util.Arrays.fill(withMedian, 0, 300, fixedMedian);
    java.util.Arrays.fill(withMedian, 1080, 1380, fixedMedian);
    double stepMean = RegisteredExtent.medianStep(withMean);
    // The step the MPR measures on the reconstruction compared to the one of the fixed series
    assertFalse(
        org.weasis.dicom.viewer2d.mpr.LinkedGrid.similar(
            new Vector3d(0.38, 0.38, fixedMedian), new Vector3d(0.38, 0.38, stepMean)));
    // With the step of the fixed series imposed, both volumes have the same step
    assertTrue(
        org.weasis.dicom.viewer2d.mpr.LinkedGrid.similar(
            new Vector3d(0.38, 0.38, fixedMedian), new Vector3d(0.38, 0.38, fixedMedian)));
    assertEquals(fixedMedian, RegisteredExtent.medianStep(withMedian), 1e-4);
  }
}
