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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RegisteredOverlayColorTest {

  @Test
  void unknown_or_missing_name_gives_orange() {
    assertEquals(RegisteredOverlayColor.ORANGE, RegisteredOverlayColor.of(null));
    assertEquals(RegisteredOverlayColor.ORANGE, RegisteredOverlayColor.of("purple"));
    assertEquals(RegisteredOverlayColor.INVERTED, RegisteredOverlayColor.of("inverted"));
  }

  @Test
  void orange_has_no_blue_and_full_red_at_full_intensity() {
    assertArrayEquals(new int[] {0, 140, 255}, RegisteredOverlayColor.ORANGE.bgr(255));
    assertArrayEquals(new int[] {0, 0, 0}, RegisteredOverlayColor.ORANGE.bgr(0));
  }

  @Test
  void same_keeps_the_gray_and_inverted_flips_it() {
    assertArrayEquals(new int[] {90, 90, 90}, RegisteredOverlayColor.SAME.bgr(90));
    assertArrayEquals(new int[] {165, 165, 165}, RegisteredOverlayColor.INVERTED.bgr(90));
  }

  @Test
  void lookup_tables_cover_every_gray_level() {
    byte[][] tables = RegisteredOverlayColor.INVERTED.lookupTables();
    assertEquals(3, tables.length);
    assertEquals((byte) 255, tables[0][0]);
    assertEquals((byte) 0, tables[2][255]);
  }
}
