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

/** How the registered series is colored in the overlay and checkerboard comparisons. */
public enum RegisteredOverlayColor {
  /** Shades of orange, so the registered series stands out from the gray fixed one. */
  ORANGE,
  /** The same gray shades as the fixed series. */
  SAME,
  /** The gray negative: identical images blend into a uniform gray, differences stand out. */
  INVERTED;

  public static final RegisteredOverlayColor DEFAULT = ORANGE;

  /** The color named {@code name}, or the default one when it is null or unknown. */
  public static RegisteredOverlayColor of(String name) {
    if (name != null) {
      for (RegisteredOverlayColor color : values()) {
        if (color.name().equalsIgnoreCase(name)) {
          return color;
        }
      }
    }
    return DEFAULT;
  }

  /** The B, G and R (0-255) of a gray level {@code gray} (0-255) in this color. */
  int[] bgr(int gray) {
    return switch (this) {
      case ORANGE -> new int[] {0, (int) Math.round(gray * ORANGE_GREEN), gray};
      case SAME -> new int[] {gray, gray, gray};
      case INVERTED -> new int[] {255 - gray, 255 - gray, 255 - gray};
    };
  }

  /** Green of an orange (255, 140, 0) at full intensity. */
  private static final double ORANGE_GREEN = 140.0 / 255.0;

  /** The 256-entry lookup tables {@code [B][G][R]} of this color. */
  byte[][] lookupTables() {
    byte[][] tables = new byte[3][256];
    for (int gray = 0; gray < 256; gray++) {
      int[] bgr = bgr(gray);
      for (int channel = 0; channel < 3; channel++) {
        tables[channel][gray] = (byte) bgr[channel];
      }
    }
    return tables;
  }
}
