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
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import org.weasis.opencv.data.PlanarImage;
import org.weasis.opencv.natives.NativeLibrary;

/**
 * Resamples a real {@link VolumeFloat} whose voxel value encodes its own coordinates, so a
 * registration matrix with integer offsets must copy exact voxels.
 */
class FusionVolumeResamplerVolumeTest {

  private static final int SIZE = 16;
  private static final int WIDTH = 4;
  private static final int HEIGHT = 3;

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

  private static float code(int x, int y, int z) {
    return x + 100f * y + 10000f * z;
  }

  /** Voxel grid equals LPS millimeters; the stack-less volume cannot map LPS itself. */
  private static VolumeFloat volume(boolean constant) throws IOException {
    VolumeFloat volume = spy(new VolumeFloat(SIZE, SIZE, SIZE, 1, null));
    doAnswer(
            inv -> {
              Vector3d lps = inv.getArgument(0);
              return ((Vector3d) inv.getArgument(1)).set(lps);
            })
        .when(volume)
        .lpsToVoxel(any(Vector3d.class), any(Vector3d.class));
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      for (int z = 0; z < SIZE; z++) {
        for (int y = 0; y < SIZE; y++) {
          for (int x = 0; x < SIZE; x++) {
            out.writeFloat(constant ? 100f : code(x, y, z));
          }
        }
      }
    }
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
      for (int z = 0; z < SIZE; z++) {
        for (int y = 0; y < SIZE; y++) {
          for (int x = 0; x < SIZE; x++) {
            volume.readVolume(in, x, y, z);
          }
        }
      }
    }
    return volume;
  }

  /** Axial plane at z = 5 whose pixel (row r, column c) lies at LPS (2 + c, 3 + r, 5). */
  private static GeometryOfSlice plane() {
    return new GeometryOfSlice(
        new Vector3d(1, 0, 0),
        new Vector3d(0, 1, 0),
        new Vector3d(2, 3, 5),
        new Vector3d(1, 1, 1),
        1,
        new Vector3d(WIDTH, HEIGHT, 1));
  }

  private static float[] values(PlanarImage img) {
    assertNotNull(img);
    float[] data = new float[WIDTH * HEIGHT];
    img.toMat().get(0, 0, data);
    return data;
  }

  @Test
  void identityCopiesTheVoxelsUnderThePlane() throws IOException {
    float[] data =
        values(FusionVolumeResampler.resampleToValue(volume(false), plane(), WIDTH, HEIGHT));
    for (int r = 0; r < HEIGHT; r++) {
      for (int c = 0; c < WIDTH; c++) {
        assertEquals(code(2 + c, 3 + r, 5), data[r * WIDTH + c]);
      }
    }
  }

  @Test
  void translationSamplesTheShiftedVoxels() throws IOException {
    double[] shift = {1, 0, 0, 1, 0, 1, 0, 2, 0, 0, 1, 3, 0, 0, 0, 1};
    float[] data =
        values(FusionVolumeResampler.resampleToValue(volume(false), plane(), WIDTH, HEIGHT, shift));
    for (int r = 0; r < HEIGHT; r++) {
      for (int c = 0; c < WIDTH; c++) {
        assertEquals(code(3 + c, 5 + r, 8), data[r * WIDTH + c]);
      }
    }
  }

  @Test
  void quarterTurnAboutZSamplesTheRotatedVoxels() throws IOException {
    // (x, y, z) -> (10 - y, x, z): pixel at (2 + c, 3 + r, 5) reads voxel (7 - r, 2 + c, 5).
    double[] quarterTurn = {0, -1, 0, 10, 1, 0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    float[] data =
        values(
            FusionVolumeResampler.resampleToValue(
                volume(false), plane(), WIDTH, HEIGHT, quarterTurn));
    for (int r = 0; r < HEIGHT; r++) {
      for (int c = 0; c < WIDTH; c++) {
        assertEquals(code(7 - r, 2 + c, 5), data[r * WIDTH + c]);
      }
    }
  }

  @Test
  void samplingOutsideTheVolumeYieldsNaN() throws IOException {
    double[] farAway = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 40, 0, 0, 0, 1};
    for (float v :
        values(
            FusionVolumeResampler.resampleToValue(
                volume(false), plane(), WIDTH, HEIGHT, farAway))) {
      assertTrue(Float.isNaN(v));
    }
  }

  @Test
  void grayPathWindowsTheRegisteredSamples() throws IOException {
    PlanarImage inside =
        FusionVolumeResampler.resampleToGray(
            volume(true),
            plane(),
            WIDTH,
            HEIGHT,
            0,
            255,
            new double[] {1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 1, 0, 0, 0, 1});
    PlanarImage outside =
        FusionVolumeResampler.resampleToGray(
            volume(true),
            plane(),
            WIDTH,
            HEIGHT,
            0,
            255,
            new double[] {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 40, 0, 0, 0, 1});
    assertNotNull(inside);
    assertNotNull(outside);
    byte[] in = new byte[WIDTH * HEIGHT];
    byte[] out = new byte[WIDTH * HEIGHT];
    inside.toMat().get(0, 0, in);
    outside.toMat().get(0, 0, out);
    for (int i = 0; i < in.length; i++) {
      assertEquals(100, in[i] & 0xFF);
      assertEquals(0, out[i] & 0xFF);
    }
  }

  @Test
  void registeredValuesInterpolateInsideAndFallBackToTheMinimumOutside() throws IOException {
    VolumeFloat volume = volume(false);
    double[] shift = {1, 0, 0, 1, 0, 1, 0, 2, 0, 0, 1, 3, 0, 0, 0, 1};
    float[] inside =
        values(
            FusionVolumeResampler.resampleRegisteredValues(volume, plane(), WIDTH, HEIGHT, shift));
    for (int r = 0; r < HEIGHT; r++) {
      for (int c = 0; c < WIDTH; c++) {
        assertEquals(code(3 + c, 5 + r, 8), inside[r * WIDTH + c]);
      }
    }
    double[] farAway = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 40, 0, 0, 0, 1};
    float[] outside =
        values(
            FusionVolumeResampler.resampleRegisteredValues(
                volume, plane(), WIDTH, HEIGHT, farAway));
    for (float v : outside) {
      assertEquals((float) volume.getMinimumAsDouble(), v);
    }
  }
}
