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

import java.util.Arrays;
import java.util.List;
import org.joml.Vector3d;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;

/**
 * Range of slice indices, along the fixed stack, that the moving volume covers: index 0 is the
 * first fixed slice and indices outside 0..count-1 continue the stack beyond its ends.
 */
record RegisteredExtent(int first, int last) {

  /** Safety bound on the number of slices added at each end. */
  static final int MAX_EXTRA = 600;

  /**
   * @param fixedToMoving rigid transform from the fixed to the moving space (row-major 4x4)
   * @param movingPoints points of the moving volume in the moving space
   * @param origin position of the first fixed slice
   * @param normal unit normal of the fixed slices
   * @param step signed distance in mm between two fixed slices along the normal
   * @param count number of fixed slices
   */
  static RegisteredExtent of(
      double[] fixedToMoving,
      List<Vector3d> movingPoints,
      Vector3d origin,
      Vector3d normal,
      double step,
      int count) {
    int first = 0;
    int last = count - 1;
    if (fixedToMoving == null
        || fixedToMoving.length != 16
        || movingPoints.isEmpty()
        || Math.abs(step) < 1e-6) {
      return new RegisteredExtent(first, last);
    }
    double min = Double.MAX_VALUE;
    double max = -Double.MAX_VALUE;
    for (Vector3d p : movingPoints) {
      double index = new Vector3d(toFixed(fixedToMoving, p)).sub(origin).dot(normal) / step;
      min = Math.min(min, index);
      max = Math.max(max, index);
    }
    first = Math.max(Math.min(first, (int) Math.floor(min)), -MAX_EXTRA);
    last = Math.min(Math.max(last, (int) Math.ceil(max)), count - 1 + MAX_EXTRA);
    return new RegisteredExtent(first, last);
  }

  /** Median of the distances between consecutive slices, with the direction of the stack. */
  static double medianStep(double[] steps) {
    double[] magnitudes = new double[steps.length];
    double total = 0;
    for (int i = 0; i < steps.length; i++) {
      magnitudes[i] = Math.abs(steps[i]);
      total += steps[i];
    }
    Arrays.sort(magnitudes);
    return Math.copySign(magnitudes[magnitudes.length / 2], total);
  }

  int count() {
    return last - first + 1;
  }

  /** Inverse of a rigid transform applied to a point. */
  static Vector3d toFixed(double[] m, Vector3d p) {
    double x = p.x - m[3];
    double y = p.y - m[7];
    double z = p.z - m[11];
    return new Vector3d(
        m[0] * x + m[4] * y + m[8] * z,
        m[1] * x + m[5] * y + m[9] * z,
        m[2] * x + m[6] * y + m[10] * z);
  }

  /** Pixels added on each side of the fixed slice so that the moving volume fits in the plane. */
  record Padding(int left, int top, int right, int bottom) {
    static final Padding NONE = new Padding(0, 0, 0, 0);

    /** Largest width or height of a reconstructed slice, which bounds the memory it takes. */
    static final int MAX_SIZE = 800;

    static Padding of(double[] fixedToMoving, List<Vector3d> movingPoints, GeometryOfSlice plane) {
      if (fixedToMoving == null || fixedToMoving.length != 16 || movingPoints.isEmpty()) {
        return NONE;
      }
      Vector3d spacing = plane.getVoxelSpacing();
      int width = (int) plane.getDimensions().y;
      int height = (int) plane.getDimensions().x;
      double minX = Double.MAX_VALUE;
      double maxX = -Double.MAX_VALUE;
      double minY = Double.MAX_VALUE;
      double maxY = -Double.MAX_VALUE;
      for (Vector3d p : movingPoints) {
        Vector3d d = toFixed(fixedToMoving, p).sub(plane.getTLHC());
        double x = d.dot(plane.getRow()) / spacing.x;
        double y = d.dot(plane.getColumn()) / spacing.y;
        minX = Math.min(minX, x);
        maxX = Math.max(maxX, x);
        minY = Math.min(minY, y);
        maxY = Math.max(maxY, y);
      }
      int[] horizontal = fit(minX, maxX, width);
      int[] vertical = fit(minY, maxY, height);
      return new Padding(horizontal[0], vertical[0], horizontal[1], vertical[1]);
    }

    /** Pixels to add before and after the 0..size range to reach min and max, within the limit. */
    private static int[] fit(double min, double max, int size) {
      int before = Math.max(0, (int) Math.ceil(-min));
      int after = Math.max(0, (int) Math.ceil(max - size));
      int room = Math.max(0, MAX_SIZE - size);
      if (before + after > room) {
        before = before * room / (before + after);
        after = room - before;
        if (after > Math.max(0, (int) Math.ceil(max - size))) {
          after = Math.max(0, (int) Math.ceil(max - size));
        }
      }
      return new int[] {before, after};
    }

    boolean isNone() {
      return left == 0 && top == 0 && right == 0 && bottom == 0;
    }
  }
}
