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

import org.joml.Vector3d;

/** Coordinates of the center of an MPR volume, shared by the volumes of a linked pair. */
public final class LinkedGrid {
  private LinkedGrid() {}

  /** Position of a voxel in the center space, a cube of sliceSize centered on the volume. */
  static Vector3d centerOfVoxel(Vector3d voxel, Vector3d ratio, Vector3d size, int sliceSize) {
    double half = sliceSize / 2.0;
    return new Vector3d(
        half + ratio.x * (voxel.x - size.x / 2.0),
        half + ratio.y * (voxel.y - size.y / 2.0),
        half + ratio.z * (voxel.z - size.z / 2.0));
  }

  /** Relative difference allowed between the voxel steps of two volumes of a linked pair. */
  public static final double RATIO_TOLERANCE = 1e-4;

  public static boolean similar(Vector3d a, Vector3d b) {
    return Math.abs(a.x - b.x) <= RATIO_TOLERANCE * a.x
        && Math.abs(a.y - b.y) <= RATIO_TOLERANCE * a.y
        && Math.abs(a.z - b.z) <= RATIO_TOLERANCE * a.z;
  }

  /**
   * The shift of the pan, in the space of the center, that keeps a patient point at the same place
   * on the screen: the image of a volume is centered on that volume, not on the patient point.
   *
   * @param gridOffset the center of the second volume minus the one of the first, for one point
   */
  public static Vector3d panShift(Vector3d gridOffset, int fromSliceSize, int toSliceSize) {
    double half = (toSliceSize - fromSliceSize) / 2.0;
    return new Vector3d(gridOffset).sub(half, half, half);
  }
}
