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

class CursorWrapTest {

  @Test
  void insidePositionIsNotShifted() {
    assertEquals(0, CursorWrap.shift(CursorWrap.MARGIN, 500));
    assertEquals(0, CursorWrap.shift(250, 500));
    assertEquals(0, CursorWrap.shift(500 - CursorWrap.MARGIN, 500));
  }

  @Test
  void leavingOneEdgeComesBackFromTheOther() {
    int size = 500;
    int span = size - 2 * CursorWrap.MARGIN;
    assertEquals(span, CursorWrap.shift(CursorWrap.MARGIN - 1, size));
    assertEquals(-span, CursorWrap.shift(size - CursorWrap.MARGIN + 1, size));
  }

  @Test
  void fastMovesFarOutsideLandInside() {
    int size = 500;
    for (int p : new int[] {-1300, -7, 2, 498, 503, 2100}) {
      int q = p + CursorWrap.shift(p, size);
      assertEquals(true, q >= CursorWrap.MARGIN && q <= size - CursorWrap.MARGIN, "p=" + p);
    }
  }

  @Test
  void tinyComponentIsNeverWrapped() {
    assertEquals(0, CursorWrap.shift(-50, 10));
  }
}
