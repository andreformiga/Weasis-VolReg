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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;

class CrosshairMarkTest {

  private static GeometryOfSlice axialSliceAt(double z) {
    return new GeometryOfSlice(
        new Vector3d(1, 0, 0),
        new Vector3d(0, 1, 0),
        new Vector3d(0, 0, z),
        new Vector3d(0.5, 0.5, 2.0),
        2.0,
        new Vector3d(100, 100, 1));
  }

  @Test
  void drawsTheMarkOnlyForAPointInsideTheSlice() {
    var geometry = axialSliceAt(10);
    assertNotNull(CrosshairMark.positionInSlice(geometry, new Vector3d(20, 10, 10.9)));
    assertNotNull(CrosshairMark.positionInSlice(geometry, new Vector3d(20, 10, 9.1)));
    assertNull(CrosshairMark.positionInSlice(geometry, new Vector3d(20, 10, 11.5)));
    assertNull(CrosshairMark.positionInSlice(geometry, new Vector3d(20, 10, 4)));
  }

  @Test
  void placesTheMarkAtTheImagePositionOfThePoint() {
    var point = CrosshairMark.positionInSlice(axialSliceAt(10), new Vector3d(20, 10, 10));
    assertEquals(40, point.getX(), 1e-6);
    assertEquals(20, point.getY(), 1e-6);
  }

  @Test
  void missingGeometryGivesNoMark() {
    assertNull(CrosshairMark.positionInSlice(null, new Vector3d()));
  }

  @Test
  void styleSelectsLinesAndMark() {
    assertTrue(CrosshairMark.showsLines(CrosshairMark.STYLE_LINES));
    assertFalse(CrosshairMark.showsMark(CrosshairMark.STYLE_LINES));
    assertFalse(CrosshairMark.showsLines(CrosshairMark.STYLE_MARK));
    assertTrue(CrosshairMark.showsMark(CrosshairMark.STYLE_MARK));
    assertTrue(CrosshairMark.showsLines(CrosshairMark.STYLE_BOTH));
    assertTrue(CrosshairMark.showsMark(CrosshairMark.STYLE_BOTH));
  }
}
