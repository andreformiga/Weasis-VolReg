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

import java.util.List;
import org.joml.Vector3d;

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
}
