/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d;

import java.awt.geom.Point2D;
import org.joml.Vector3d;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;

/** Placement of the small crosshair mark that relates one physical point across views. */
public final class CrosshairMark {

  /** Only the crosshair lines, as before. */
  public static final int STYLE_LINES = 0;

  /** Only the small mark. */
  public static final int STYLE_MARK = 1;

  public static final int STYLE_BOTH = 2;

  private CrosshairMark() {}

  public static boolean showsLines(int style) {
    return style != STYLE_MARK;
  }

  public static boolean showsMark(int style) {
    return style != STYLE_LINES;
  }

  /**
   * The image position of a patient point, or null when the point is farther from the slice than
   * half its thickness, where the mark would not be the exact place.
   */
  public static Point2D positionInSlice(GeometryOfSlice geometry, Vector3d point) {
    if (geometry == null
        || point == null
        || geometry.getTLHC() == null
        || geometry.getNormal() == null
        || geometry.getVoxelSpacing() == null) {
      return null;
    }
    double tolerance =
        Math.max(geometry.getSliceThickness(), geometry.getVoxelSpacing().z) * 0.5 + 1e-3;
    double distance =
        Math.abs(geometry.getNormal().dot(new Vector3d(point).sub(geometry.getTLHC())));
    return distance > tolerance ? null : geometry.getImagePosition(point);
  }
}
