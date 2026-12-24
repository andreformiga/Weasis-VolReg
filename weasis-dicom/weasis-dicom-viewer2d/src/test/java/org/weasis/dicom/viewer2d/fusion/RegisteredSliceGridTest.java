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
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;
import org.weasis.dicom.viewer2d.mpr.VolumeFloat;
import org.weasis.opencv.natives.NativeLibrary;

/**
 * Every slice of the reconstruction, on the grid of an oblique fixed acquisition, must hold the
 * moving values found at the registered position of each of its pixels. The moving volume is also
 * oblique, with other voxel sizes and a thicker slice step.
 */
class RegisteredSliceGridTest {

  private static final int NX = 40;
  private static final int NY = 40;
  private static final int NZ = 24;
  private static final double[] MOVING_SPACING = {1.0, 1.0, 3.0};
  private static final int WIDTH = 8;
  private static final int HEIGHT = 6;
  private static final double FIXED_STEP_MM = 1.2;
  private static final double TILT = Math.toRadians(20);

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

  /** Voxel axes of the moving volume in LPS: rotated about X by TILT. */
  private static Vector3d[] movingAxes() {
    return new Vector3d[] {
      new Vector3d(1, 0, 0),
      new Vector3d(0, Math.cos(TILT), Math.sin(TILT)),
      new Vector3d(0, -Math.sin(TILT), Math.cos(TILT))
    };
  }

  private static Vector3d movingOrigin() {
    return new Vector3d(-20, -20, -36);
  }

  private static Vector3d toVoxel(Vector3d lps) {
    Vector3d[] axes = movingAxes();
    Vector3d d = new Vector3d(lps).sub(movingOrigin());
    return new Vector3d(
        d.dot(axes[0]) / MOVING_SPACING[0],
        d.dot(axes[1]) / MOVING_SPACING[1],
        d.dot(axes[2]) / MOVING_SPACING[2]);
  }

  private static double field(Vector3d voxel) {
    return voxel.x + 2 * voxel.y + 3 * voxel.z;
  }

  private static VolumeFloat movingVolume() throws IOException {
    VolumeFloat volume = spy(new VolumeFloat(NX, NY, NZ, 1, null));
    doAnswer(inv -> ((Vector3d) inv.getArgument(1)).set(toVoxel(inv.getArgument(0))))
        .when(volume)
        .lpsToVoxel(any(Vector3d.class), any(Vector3d.class));
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      for (int z = 0; z < NZ; z++) {
        for (int y = 0; y < NY; y++) {
          for (int x = 0; x < NX; x++) {
            out.writeFloat((float) field(new Vector3d(x, y, z)));
          }
        }
      }
    }
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      for (int z = 0; z < NZ; z++) {
        for (int y = 0; y < NY; y++) {
          for (int x = 0; x < NX; x++) {
            volume.readVolume(in, x, y, z);
          }
        }
      }
    }
    return volume;
  }

  /** Fixed to moving: a turn of 5 degrees about Z and a shift. */
  private static double[] fixedToMoving() {
    double a = Math.toRadians(5);
    return new double[] {
      Math.cos(a), -Math.sin(a), 0, 2, Math.sin(a), Math.cos(a), 0, -1, 0, 0, 1, 3, 0, 0, 0, 1
    };
  }

  private static Vector3d apply(double[] m, Vector3d p) {
    return new Vector3d(
        m[0] * p.x + m[1] * p.y + m[2] * p.z + m[3],
        m[4] * p.x + m[5] * p.y + m[6] * p.z + m[7],
        m[8] * p.x + m[9] * p.y + m[10] * p.z + m[11]);
  }

  @Test
  void everySliceOfTheFixedGridHoldsTheRegisteredMovingValues() throws IOException {
    VolumeFloat volume = movingVolume();
    double[] matrix = fixedToMoving();
    Vector3d row = new Vector3d(1, 0, 0);
    // Fixed acquisition tilted by 10 degrees about X, slices stacked along its own normal.
    double tilt = Math.toRadians(10);
    Vector3d col = new Vector3d(0, Math.cos(tilt), Math.sin(tilt));
    Vector3d normal = new Vector3d(row).cross(col).normalize();
    double[] pixelSpacing = {0.8, 0.8};

    for (int k = -3; k <= 3; k++) {
      Vector3d position = new Vector3d(-3, -2, 0).add(new Vector3d(normal).mul(k * FIXED_STEP_MM));
      GeometryOfSlice geometry =
          new GeometryOfSlice(
              row,
              col,
              position,
              new Vector3d(pixelSpacing[0], pixelSpacing[1], FIXED_STEP_MM),
              FIXED_STEP_MM,
              new Vector3d(WIDTH, HEIGHT, 1));
      var image =
          FusionVolumeResampler.resampleRegisteredValues(volume, geometry, WIDTH, HEIGHT, matrix);
      assertNotNull(image);
      float[] data = new float[WIDTH * HEIGHT];
      image.toMat().get(0, 0, data);
      for (int r = 0; r < HEIGHT; r++) {
        for (int c = 0; c < WIDTH; c++) {
          Vector3d lps =
              new Vector3d(position)
                  .add(new Vector3d(row).mul(c * pixelSpacing[0]))
                  .add(new Vector3d(col).mul(r * pixelSpacing[1]));
          double expected = field(toVoxel(apply(matrix, lps)));
          assertEquals(
              expected, data[r * WIDTH + c], 1.0e-2, "slice " + k + " row " + r + " col " + c);
        }
      }
    }
  }
}
