/*
 * Copyright (c) 2024 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import java.awt.event.InputEvent;

/** Degrees per pixel of the free rotation drag, from the user preference and the modifier keys. */
public final class FreeRotationSpeed {
  public static final String PROPERTY = "mpr.free.rotation.speed"; // NON-NLS
  public static final int DEFAULT_PERCENT = 100;
  public static final int MIN_PERCENT = 20;
  public static final int MAX_PERCENT = 300;

  private static final double BASE_DEGREES_PER_PIXEL = 0.25;
  private static final double FINE = 0.25;
  private static final double FAST = 2.5;

  private FreeRotationSpeed() {}

  /** Shift for fine control, Ctrl for a fast turn, both cancel out. */
  static double degreesPerPixel(int percent, int modifiersEx) {
    int clamped = Math.clamp(percent, MIN_PERCENT, MAX_PERCENT);
    boolean shift = (modifiersEx & InputEvent.SHIFT_DOWN_MASK) != 0;
    boolean ctrl = (modifiersEx & InputEvent.CTRL_DOWN_MASK) != 0;
    double keys = shift == ctrl ? 1.0 : shift ? FINE : FAST;
    return BASE_DEGREES_PER_PIXEL * clamped / 100.0 * keys;
  }
}
