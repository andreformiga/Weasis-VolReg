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

import java.awt.event.InputEvent;
import org.junit.jupiter.api.Test;

class FreeRotationSpeedTest {

  @Test
  void defaultIsAQuarterDegreePerPixel() {
    assertEquals(0.25, FreeRotationSpeed.degreesPerPixel(FreeRotationSpeed.DEFAULT_PERCENT, 0));
  }

  @Test
  void preferenceScalesTheSpeedAndIsClamped() {
    assertEquals(0.125, FreeRotationSpeed.degreesPerPixel(50, 0), 1e-12);
    assertEquals(0.25 * 3, FreeRotationSpeed.degreesPerPixel(10_000, 0), 1e-12);
    assertEquals(0.25 * 0.2, FreeRotationSpeed.degreesPerPixel(0, 0), 1e-12);
  }

  @Test
  void shiftIsFineCtrlIsFastAndBothCancel() {
    assertEquals(0.0625, FreeRotationSpeed.degreesPerPixel(100, InputEvent.SHIFT_DOWN_MASK));
    assertEquals(0.625, FreeRotationSpeed.degreesPerPixel(100, InputEvent.CTRL_DOWN_MASK));
    assertEquals(
        0.25,
        FreeRotationSpeed.degreesPerPixel(
            100, InputEvent.SHIFT_DOWN_MASK | InputEvent.CTRL_DOWN_MASK));
  }
}
