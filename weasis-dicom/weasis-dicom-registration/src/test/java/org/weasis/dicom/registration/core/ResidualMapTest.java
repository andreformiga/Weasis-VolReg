/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import org.itk.simple.Image;
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.SimpleITK;
import org.itk.simple.VectorDouble;
import org.itk.simple.VectorUInt32;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** A synthetic spherical skull (synthetic data only) whose copy is displaced by a known offset. */
class ResidualMapTest {

  private static final int SIZE = 100;
  private static final double SPACING_MM = 1.0;
  private static final double RADIUS_MM = 44;

  @BeforeAll
  static void loadSimpleItk() {
    boolean loaded;
    try {
      SimpleItkNativeLoader.ensureLoaded();
      loaded = true;
    } catch (IllegalStateException | UnsatisfiedLinkError e) {
      loaded = false;
    }
    assumeTrue(loaded, "SimpleITK native library unavailable, skipping");
  }

  @Test
  void reportsTheOffsetOfTheMovingSkullInEverySector() {
    double[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    ResidualMap.Result result = measure(new double[] {1.0, 0, 0}, identity);
    assertNotNull(result);
    assertEquals(8, result.sectors().size());
    for (ResidualMap.Sector s : result.sectors()) {
      assertEquals(1.0, s.offset()[0], 0.1, s.name());
      assertEquals(0.0, s.offset()[1], 0.1, s.name());
      assertEquals(0.0, s.offset()[2], 0.1, s.name());
    }
    assertEquals(0.0, result.fit().scale(), 0.01);
  }

  @Test
  void aShiftCorrectedByThePoseLeavesNoOffset() {
    // The pose maps a fixed point p to the moving point p + (1, 0, 0), which is where the moving
    // skull sits.
    double[] shift = {1, 0, 0, 1.0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    ResidualMap.Result result = measure(new double[] {1.0, 0, 0}, shift);
    assertNotNull(result);
    for (ResidualMap.Sector s : result.sectors()) {
      assertEquals(0.0, s.offset()[0], 0.1, s.name());
    }
  }

  private static ResidualMap.Result measure(double[] movingShift, double[] pose) {
    Image fixed = skull(new double[] {0, 0, 0});
    Image moving = skull(movingShift);
    Image bone = SimpleITK.greater(fixed, 50.0);
    Image band = SimpleITK.binaryDilate(bone, new VectorUInt32(new long[] {3, 3, 3}));
    try {
      return ResidualMap.measure(fixed, moving, band, new double[] {0, 0, 0}, pose, null);
    } finally {
      fixed.delete();
      moving.delete();
      bone.delete();
      band.delete();
    }
  }

  /** A shell around {@code center} with soft edges, in an image centered on the origin. */
  private static Image skull(double[] center) {
    Image image = new Image(SIZE, SIZE, SIZE, PixelIDValueEnum.sitkFloat32);
    image.setSpacing(new VectorDouble(new double[] {SPACING_MM, SPACING_MM, SPACING_MM}));
    double half = SIZE * SPACING_MM / 2;
    image.setOrigin(new VectorDouble(new double[] {-half, -half, -half}));
    FloatBuffer data = image.getBufferAsByteBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer();
    for (int z = 0; z < SIZE; z++) {
      for (int y = 0; y < SIZE; y++) {
        for (int x = 0; x < SIZE; x++) {
          double dx = -half + x * SPACING_MM - center[0];
          double dy = -half + y * SPACING_MM - center[1];
          double dz = -half + z * SPACING_MM - center[2];
          double r = Math.sqrt(dx * dx + dy * dy + dz * dz);
          double v = 600 * Math.max(0, Math.min(1, (4 - Math.abs(r - RADIUS_MM)) / 2));
          data.put((z * SIZE + y) * SIZE + x, (float) v);
        }
      }
    }
    return image;
  }
}
