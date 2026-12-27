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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.itk.simple.Euler3DTransform;
import org.itk.simple.Image;
import org.itk.simple.InterpolatorEnum;
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.SimpleITK;
import org.itk.simple.Transform;
import org.itk.simple.VectorDouble;
import org.itk.simple.VectorUInt32;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.registration.api.RegistrationParameters;

/**
 * Registers a synthetic volume against a copy moved by a known rigid transform and checks that the
 * returned Fixed to Moving matrix maps points like that transform. It needs the SimpleITK native
 * library for the current platform and is skipped when it cannot be loaded.
 */
class SimpleItkRegistrationRecoveryTest {

  private static final int SIZE = 40;
  private static final double SPACING_MM = 2.0;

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
  void recovers_a_known_rotation_and_translation() {
    Image fixed = blobs();
    Euler3DTransform known = new Euler3DTransform();
    known.setRotation(0.0, 0.0, Math.toRadians(6));
    known.setTranslation(vector(3.0, -2.0, 1.5));
    // Moving(q) = Fixed(known^-1(q)), so that a fixed point p corresponds to the moving point
    // known(p).
    Transform inverse = known.getInverse();
    Image moving = SimpleITK.resample(fixed, fixed, inverse, InterpolatorEnum.sitkLinear, 0.0);

    RegistrationParameters params =
        new RegistrationParameters(
            32, 1.0, 2.0, 1.0e-4, 200, 0.5, new long[] {2, 1}, new double[] {1.0, 0.0}, true, true);
    SimpleItkRigidRegistrationService.Outcome outcome =
        SimpleItkRigidRegistrationService.registerImages(fixed, moving, params, null, null);

    assertTrue(outcome.startDisagreementMm() < 1.0, "the two starts agree");
    double[] m = outcome.fixedToMoving4x4();
    double[][] points = {{20, 30, 40}, {50, 25, 35}, {35, 55, 45}, {40, 40, 40}};
    for (double[] p : points) {
      VectorDouble expected = known.transformPoint(vector(p[0], p[1], p[2]));
      double[] actual = apply(m, p);
      assertEquals(expected.get(0), actual[0], 1.0, "x");
      assertEquals(expected.get(1), actual[1], 1.0, "y");
      assertEquals(expected.get(2), actual[2], 1.0, "z");
    }
  }

  @Test
  void recovers_a_pitch_with_a_table_fixed_to_the_scanner() {
    Image fixedHead = airAround(blobs());
    Euler3DTransform known = new Euler3DTransform();
    known.setRotation(Math.toRadians(12), 0.0, Math.toRadians(4));
    known.setTranslation(vector(3.0, -2.0, 1.5));
    Image movingHead =
        SimpleITK.resample(
            fixedHead, fixedHead, known.getInverse(), InterpolatorEnum.sitkLinear, -1000.0);
    Image fixed = withTable(fixedHead);
    Image moving = withTable(movingHead);

    RegistrationParameters params =
        new RegistrationParameters(
            32,
            1.0,
            2.0,
            1.0e-4,
            200,
            0.5,
            new long[] {2, 1},
            new double[] {1.0, 0.0},
            true,
            false,
            true,
            true);
    double[] m =
        SimpleItkRigidRegistrationService.registerImages(fixed, moving, params, null, null)
            .fixedToMoving4x4();

    double[][] points = {{20, 30, 40}, {50, 25, 35}, {35, 55, 45}, {40, 40, 40}};
    for (double[] p : points) {
      VectorDouble expected = known.transformPoint(vector(p[0], p[1], p[2]));
      double[] actual = apply(m, p);
      assertEquals(expected.get(0), actual[0], 1.5, "x");
      assertEquals(expected.get(1), actual[1], 1.5, "y");
      assertEquals(expected.get(2), actual[2], 1.5, "z");
    }
  }

  @Test
  void mutual_information_recovers_a_large_pitch_from_several_starts() {
    Image fixed = airAround(blobs());
    Euler3DTransform known = new Euler3DTransform();
    known.setRotation(Math.toRadians(-28), 0.0, Math.toRadians(6));
    known.setTranslation(vector(3.0, -2.0, 1.5));
    Image moving =
        SimpleITK.resample(fixed, fixed, known.getInverse(), InterpolatorEnum.sitkLinear, -1000.0);
    // Different contrast: the metric must be mutual information, not mean squares.
    moving = SimpleITK.multiply(moving, -0.5);

    RegistrationParameters params =
        new RegistrationParameters(
            32,
            1.0,
            2.0,
            1.0e-4,
            200,
            0.5,
            new long[] {4, 2, 1},
            new double[] {2.0, 1.0, 0.0},
            true,
            false,
            false,
            false,
            true);
    double[] m =
        SimpleItkRigidRegistrationService.registerImages(fixed, moving, params, null, null)
            .fixedToMoving4x4();

    double[][] points = {{20, 30, 40}, {50, 25, 35}, {35, 55, 45}, {40, 40, 40}};
    for (double[] p : points) {
      VectorDouble expected = known.transformPoint(vector(p[0], p[1], p[2]));
      double[] actual = apply(m, p);
      assertEquals(expected.get(0), actual[0], 2.0, "x");
      assertEquals(expected.get(1), actual[1], 2.0, "y");
      assertEquals(expected.get(2), actual[2], 2.0, "z");
    }
  }

  @Test
  void keeps_the_better_start_between_an_oblique_and_an_axial_grid() {
    // Fixed: blobs on a grid tilted by 20 degrees about X, other voxel sizes (like a reformatted
    // head volume). Moving: the same object on an axial grid.
    Image fixed = blobs();
    double tilt = Math.toRadians(20);
    VectorDouble direction = new VectorDouble();
    for (double v :
        new double[] {
          1, 0, 0, 0, Math.cos(tilt), -Math.sin(tilt), 0, Math.sin(tilt), Math.cos(tilt)
        }) {
      direction.add(v);
    }
    fixed.setDirection(direction);
    fixed.setOrigin(vector(10.0, -5.0, 7.0));
    Euler3DTransform known = new Euler3DTransform();
    known.setRotation(Math.toRadians(5), 0.0, Math.toRadians(25));
    known.setTranslation(vector(3.0, -2.0, 1.5));
    known.setCenter(vector(40.0, 40.0, 40.0));

    Image axial =
        new Image(new VectorUInt32(new long[] {SIZE, SIZE, SIZE}), PixelIDValueEnum.sitkFloat32);
    axial.setSpacing(vector(SPACING_MM, SPACING_MM, SPACING_MM));
    axial.setOrigin(vector(0.0, 0.0, 0.0));
    Image moving =
        SimpleITK.resample(fixed, axial, known.getInverse(), InterpolatorEnum.sitkLinear, 0.0);

    RegistrationParameters params =
        new RegistrationParameters(
            32,
            1.0,
            2.0,
            1.0e-4,
            200,
            0.5,
            new long[] {4, 2, 1},
            new double[] {2.0, 1.0, 0.0},
            true,
            true,
            true,
            false);
    // The geometric centers overlap little here, so that start alone ends far from the truth;
    // the moments start finds it and has the better metric.
    double[] m =
        SimpleItkRigidRegistrationService.registerImages(fixed, moving, params, null, null)
            .fixedToMoving4x4();

    double[][] points = {{20, 30, 40}, {50, 25, 35}, {35, 55, 45}, {40, 40, 40}};
    for (double[] p : points) {
      VectorDouble expected = known.transformPoint(vector(p[0], p[1], p[2]));
      double[] actual = apply(m, p);
      assertEquals(expected.get(0), actual[0], 1.5, "x");
      assertEquals(expected.get(1), actual[1], 1.5, "y");
      assertEquals(expected.get(2), actual[2], 1.5, "z");
    }
  }

  @Test
  void overlap_is_high_when_aligned_and_zero_when_the_volumes_are_far_apart() {
    Image fixed = blobs();
    Image moving = blobs();
    RegistrationParameters params =
        new RegistrationParameters(
            32,
            1.0,
            2.0,
            1.0e-4,
            200,
            0.5,
            new long[] {2, 1},
            new double[] {1.0, 0.0},
            true,
            false);
    double[] identity = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
    double[] far = {1, 0, 0, 500, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    assertTrue(
        SimpleItkRigidRegistrationService.overlapFraction(fixed, moving, params, identity) > 0.95);
    assertEquals(
        0.0, SimpleItkRigidRegistrationService.overlapFraction(fixed, moving, params, far), 1e-9);
  }

  /** Puts the blobs in air (-1000), like a head in a CT, keeping their inner gradients. */
  private static Image airAround(Image image) {
    for (int z = 0; z < SIZE; z++) {
      for (int y = 0; y < SIZE; y++) {
        for (int x = 0; x < SIZE; x++) {
          VectorUInt32 index = new VectorUInt32(new long[] {x, y, z});
          float v = image.getPixelAsFloat(index);
          image.setPixelAsFloat(index, v > 5f ? 5f * v : -1000f);
        }
      }
    }
    return image;
  }

  /** Adds a bright plate at the bottom that stays in place whatever the head does. */
  private static Image withTable(Image head) {
    for (int z = 0; z < 2; z++) {
      for (int y = 0; y < SIZE; y++) {
        for (int x = 0; x < SIZE; x++) {
          head.setPixelAsFloat(new VectorUInt32(new long[] {x, y, z}), 1500f);
        }
      }
    }
    return head;
  }

  private static double[] apply(double[] m, double[] p) {
    double[] out = new double[3];
    for (int r = 0; r < 3; r++) {
      out[r] = m[r * 4] * p[0] + m[r * 4 + 1] * p[1] + m[r * 4 + 2] * p[2] + m[r * 4 + 3];
    }
    return out;
  }

  private static VectorDouble vector(double x, double y, double z) {
    VectorDouble v = new VectorDouble();
    v.add(x);
    v.add(y);
    v.add(z);
    return v;
  }

  private static Image blobs() {
    Image image =
        new Image(new VectorUInt32(new long[] {SIZE, SIZE, SIZE}), PixelIDValueEnum.sitkFloat32);
    image.setSpacing(vector(SPACING_MM, SPACING_MM, SPACING_MM));
    double[][] centers = {{30, 36, 40}, {52, 30, 36}, {38, 54, 46}, {44, 42, 28}};
    double[] sigmas = {6, 5, 7, 4};
    double[] weights = {1.0, 0.8, 0.6, 1.2};
    for (int z = 0; z < SIZE; z++) {
      for (int y = 0; y < SIZE; y++) {
        for (int x = 0; x < SIZE; x++) {
          double value = 0;
          for (int i = 0; i < centers.length; i++) {
            double dx = x * SPACING_MM - centers[i][0];
            double dy = y * SPACING_MM - centers[i][1];
            double dz = z * SPACING_MM - centers[i][2];
            value +=
                weights[i] * Math.exp(-(dx * dx + dy * dy + dz * dz) / (2 * sigmas[i] * sigmas[i]));
          }
          image.setPixelAsFloat(new VectorUInt32(new long[] {x, y, z}), (float) (100 * value));
        }
      }
    }
    return image;
  }
}
