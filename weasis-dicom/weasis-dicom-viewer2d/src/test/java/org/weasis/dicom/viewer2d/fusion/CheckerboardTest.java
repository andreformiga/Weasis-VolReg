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

import org.junit.jupiter.api.Test;

class CheckerboardTest {

  @Test
  void tiles_alternate_in_both_directions() {
    assertTrue(FusionOp.isOverlayTile(0, 0, 4));
    assertTrue(FusionOp.isOverlayTile(3, 3, 4));
    assertFalse(FusionOp.isOverlayTile(4, 0, 4));
    assertFalse(FusionOp.isOverlayTile(0, 4, 4));
    assertTrue(FusionOp.isOverlayTile(4, 4, 4));
  }

  @Test
  void half_of_the_pixels_show_the_overlay() {
    int count = 0;
    for (int y = 0; y < 16; y++) {
      for (int x = 0; x < 16; x++) {
        if (FusionOp.isOverlayTile(x, y, 4)) {
          count++;
        }
      }
    }
    assertEquals(128, count);
  }
}
