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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.concurrent.atomic.AtomicInteger;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.opencv.core.CvType;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;
import org.weasis.dicom.viewer2d.mpr.Volume;
import org.weasis.dicom.viewer2d.mpr.VolumeFloat;
import org.weasis.opencv.data.PlanarImage;
import org.weasis.opencv.natives.NativeLibrary;

/**
 * Checks, on a mocked volume whose voxel coordinates equal LPS millimeters, that the registration
 * matrix is applied to every output pixel position (Fixed plane point to Moving sampling point).
 */
class FusionVolumeResamplerTransformTest {

  @BeforeAll
  static void loadNativeLibrary() {
    boolean loaded;
    try {
      NativeLibrary.loadLibraryFromLibraryName();
      loaded = true;
    } catch (UnsatisfiedLinkError e) {
      loaded = false;
    }
    assumeTrue(loaded, "OpenCV native library unavailable, skipping");
  }

  private static final int WIDTH = 5;
  private static final int HEIGHT = 4;
  private static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
  // 90 degrees about Z: (x, y, z) -> (-y, x, z), then translation (10, 20, 30).
  private static final double[] RIGID = {0, -1, 0, 10, 1, 0, 0, 20, 0, 0, 1, 30, 0, 0, 0, 1};

  /** Oblique plane (rotated about X) so that all three components vary across the image. */
  private static GeometryOfSlice plane() {
    double c = Math.cos(Math.toRadians(30));
    double s = Math.sin(Math.toRadians(30));
    return new GeometryOfSlice(
        new Vector3d(1, 0, 0),
        new Vector3d(0, c, s),
        new Vector3d(-50, 12, 7),
        new Vector3d(2.0, 3.0, 4.0),
        4.0,
        new Vector3d(WIDTH, HEIGHT, 1));
  }

  /** Mock volume: voxel coordinates equal LPS; the sampled value is one chosen voxel component. */
  private static Volume<?, ?> volume(AtomicInteger component) {
    Volume<?, ?> volume = mock(VolumeFloat.class);
    when(volume.isBasic()).thenReturn(false);
    when(volume.lpsToVoxel(any(Vector3d.class), any(Vector3d.class)))
        .thenAnswer(
            inv -> {
              Vector3d lps = inv.getArgument(0);
              return ((Vector3d) inv.getArgument(1)).set(lps);
            });
    when(volume.getNearestDouble(anyDouble(), anyDouble(), anyDouble(), anyInt()))
        .thenAnswer(
            inv ->
                switch (component.get()) {
                  case 0 -> inv.getArgument(0, Double.class);
                  case 1 -> inv.getArgument(1, Double.class);
                  default -> inv.getArgument(2, Double.class);
                });
    return volume;
  }

  private static float[] sample(double[] matrix, int component) {
    AtomicInteger selector = new AtomicInteger(component);
    PlanarImage img =
        FusionVolumeResampler.resampleToValue(volume(selector), plane(), WIDTH, HEIGHT, matrix);
    assertNotNull(img);
    assertEquals(CvType.CV_32FC1, img.type());
    float[] data = new float[WIDTH * HEIGHT];
    img.toMat().get(0, 0, data);
    return data;
  }

  /** Expected sampling point in the moving space for output pixel (r, c), in mm. */
  private static double[] expected(double[] m, int r, int c) {
    GeometryOfSlice g = plane();
    Vector3d p = new Vector3d(g.getTLHC());
    p.fma(c * g.getVoxelSpacing().x, g.getRow());
    p.fma(r * g.getVoxelSpacing().y, g.getColumn());
    return new double[] {
      m[0] * p.x + m[1] * p.y + m[2] * p.z + m[3],
      m[4] * p.x + m[5] * p.y + m[6] * p.z + m[7],
      m[8] * p.x + m[9] * p.y + m[10] * p.z + m[11]
    };
  }

  private static void assertPlaneMapped(double[] matrix) {
    for (int comp = 0; comp < 3; comp++) {
      float[] data = sample(matrix, comp);
      for (int r = 0; r < HEIGHT; r++) {
        for (int c = 0; c < WIDTH; c++) {
          assertEquals(
              expected(matrix, r, c)[comp],
              data[r * WIDTH + c],
              1e-3,
              "component " + comp + " at row " + r + ", column " + c);
        }
      }
    }
  }

  @Test
  void nullMatrixSamplesThePlaneItself() {
    assertPlaneMapped(IDENTITY);
    float[] withNull = sample(null, 0);
    float[] withIdentity = sample(IDENTITY, 0);
    for (int i = 0; i < withNull.length; i++) {
      assertEquals(withIdentity[i], withNull[i], 1e-6);
    }
  }

  @Test
  void rigidMatrixMovesEverySamplingPointFromFixedToMoving() {
    assertPlaneMapped(RIGID);
  }

  @Test
  void pureTranslationShiftsEveryComponentByItsOffset() {
    double[] shift = {1, 0, 0, 5, 0, 1, 0, -6, 0, 0, 1, 7, 0, 0, 0, 1};
    float[] shifted = sample(shift, 2);
    float[] plain = sample(IDENTITY, 2);
    for (int i = 0; i < plain.length; i++) {
      assertEquals(plain[i] + 7, shifted[i], 1e-3);
    }
  }

  @Test
  void malformedMatrixIsIgnoredLikeNoRegistration() {
    float[] ignored = sample(new double[9], 1);
    float[] plain = sample(IDENTITY, 1);
    for (int i = 0; i < plain.length; i++) {
      assertEquals(plain[i], ignored[i], 1e-6);
    }
  }

  @Test
  void inverseMatrixRecoversTheFixedPlanePoints() {
    // Rigid inverse: R^T and -R^T * t.
    double[] inverse = {0, 1, 0, -20, -1, 0, 0, 10, 0, 0, 1, -30, 0, 0, 0, 1};
    float[][] moving = {sample(RIGID, 0), sample(RIGID, 1), sample(RIGID, 2)};
    for (int r = 0; r < HEIGHT; r++) {
      for (int c = 0; c < WIDTH; c++) {
        int i = r * WIDTH + c;
        double[] fixed = expected(IDENTITY, r, c);
        double x = moving[0][i];
        double y = moving[1][i];
        double z = moving[2][i];
        assertEquals(inverse[0] * x + inverse[1] * y + inverse[2] * z + inverse[3], fixed[0], 1e-2);
        assertEquals(inverse[4] * x + inverse[5] * y + inverse[6] * z + inverse[7], fixed[1], 1e-2);
        assertEquals(
            inverse[8] * x + inverse[9] * y + inverse[10] * z + inverse[11], fixed[2], 1e-2);
      }
    }
  }
}
