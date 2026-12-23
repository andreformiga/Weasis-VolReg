/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.core.api.gui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CursorLockTest {

  @Test
  void insidePositionIsNotShifted() {
    assertEquals(0, CursorLock.shift(CursorLock.MARGIN, 500));
    assertEquals(0, CursorLock.shift(250, 500));
    assertEquals(0, CursorLock.shift(500 - CursorLock.MARGIN, 500));
  }

  @Test
  void pointerOutsideComesBackOnTheNearestEdge() {
    assertEquals(CursorLock.MARGIN, CursorLock.shift(0, 500));
    assertEquals(CursorLock.MARGIN + 1300, CursorLock.shift(-1300, 500));
    assertEquals(-(5 + CursorLock.MARGIN), CursorLock.shift(505, 500));
  }

  @Test
  void tinyComponentIsNeverShifted() {
    assertEquals(0, CursorLock.shift(-50, 4));
  }
}
