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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.itk.simple.Image;
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.VectorDouble;
import org.itk.simple.VectorUInt32;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.weasis.dicom.registration.api.RegistrationParameters;

/**
 * Two synthetic CT heads (synthetic data only): the first on an axial grid with the neck and the
 * thorax turned relative to the head and a head holder, the second on an oblique grid that covers
 * the head only, with the head turned by 50 degrees and tilted. Both have a skull defect.
 */
class CraniumSearchTest {

  private static final double SPACING_MM = 2.5;
  private static final double YAW = Math.toRadians(50);
  private static final double PITCH = Math.toRadians(15);
  private static final double OBLIQUE_TILT = Math.toRadians(15);
  private static final double[] FIXED_HEAD_CENTER = {0, 0, 0};
  private static final double[] MOVING_HEAD_CENTER = {30, -20, -500};

  /** The bone flap of the moving head sits displaced in the skull defect. */
  private static final double[] FLAP_SHIFT_MM = {6, 4, 5};

  private static double[] flap;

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
  void finds_a_head_turned_by_50_degrees_whichever_series_is_fixed() {
    Image axial = axialWithThorax();
    Image oblique = obliqueHeadOnly();
    RegistrationParameters params =
        new RegistrationParameters(
            32,
            0.2,
            2.0,
            1.0e-4,
            1000,
            0.5,
            new long[] {4, 2, 1},
            new double[] {2.0, 1.0, 0.0},
            true,
            true,
            true,
            true,
            false);

    double[] axialToOblique =
        SimpleItkRigidRegistrationService.registerImages(axial, oblique, params, null, null)
            .fixedToMoving4x4();
    assertMapsHeadPoints(axialToOblique, false);

    double[] obliqueToAxial =
        SimpleItkRigidRegistrationService.registerImages(oblique, axial, params, null, null)
            .fixedToMoving4x4();
    assertMapsHeadPoints(obliqueToAxial, true);
  }

  private static void assertMapsHeadPoints(double[] m, boolean fixedIsOblique) {
    double[][] headPoints = {{20, 30, 40}, {-30, 20, 10}, {10, -50, 20}, {0, 0, 0}, {35, 45, 55}};
    for (double[] h : headPoints) {
      double[] inAxial = add(rotate(h, 0, 0, 0), FIXED_HEAD_CENTER);
      double[] inOblique = add(rotate(h, PITCH, 0, YAW), MOVING_HEAD_CENTER);
      double[] from = fixedIsOblique ? inOblique : inAxial;
      double[] expected = fixedIsOblique ? inAxial : inOblique;
      double[] actual = apply(m, from);
      for (int i = 0; i < 3; i++) {
        assertEquals(expected[i], actual[i], 1.0, "axis " + i + " for head point");
      }
    }
  }

  private static Image axialWithThorax() {
    Image image = grid(new long[] {128, 128, 160}, new double[] {-160, -160, -300}, identity());
    fill(image, true, 0, 0, 0, FIXED_HEAD_CENTER, Math.toRadians(35));
    return image;
  }

  private static Image obliqueHeadOnly() {
    double c = Math.cos(OBLIQUE_TILT);
    double s = Math.sin(OBLIQUE_TILT);
    double[] direction = {1, 0, 0, 0, c, -s, 0, s, c};
    long[] size = {96, 112, 112};
    double[] half = {size[0] * SPACING_MM / 2, size[1] * SPACING_MM / 2, size[2] * SPACING_MM / 2};
    double[] origin = new double[3];
    for (int r = 0; r < 3; r++) {
      origin[r] =
          MOVING_HEAD_CENTER[r]
              - (direction[r * 3] * half[0]
                  + direction[r * 3 + 1] * half[1]
                  + direction[r * 3 + 2] * half[2]);
    }
    Image image = grid(size, origin, direction);
    flap = FLAP_SHIFT_MM;
    fill(image, false, PITCH, 0, YAW, MOVING_HEAD_CENTER, 0);
    flap = null;
    return image;
  }

  private static double[] identity() {
    return new double[] {1, 0, 0, 0, 1, 0, 0, 0, 1};
  }

  private static Image grid(long[] size, double[] origin, double[] direction) {
    Image image = new Image(new VectorUInt32(size), PixelIDValueEnum.sitkFloat32);
    image.setSpacing(vector(SPACING_MM, SPACING_MM, SPACING_MM));
    image.setOrigin(vector(origin[0], origin[1], origin[2]));
    VectorDouble d = new VectorDouble();
    for (double v : direction) {
      d.add(v);
    }
    image.setDirection(d);
    return image;
  }

  private static void fill(
      Image image,
      boolean withThorax,
      double pitch,
      double roll,
      double yaw,
      double[] headCenter,
      double thoraxYaw) {
    long[] size = {image.getWidth(), image.getHeight(), image.getDepth()};
    for (long z = 0; z < size[2]; z++) {
      for (long y = 0; y < size[1]; y++) {
        for (long x = 0; x < size[0]; x++) {
          VectorDouble p = image.transformIndexToPhysicalPoint(index(x, y, z));
          double[] patient = {p.get(0), p.get(1), p.get(2)};
          double[] local = subtract(patient, headCenter);
          double value = head(unrotate(local, pitch, roll, yaw));
          if (withThorax && value < -900) {
            value = thorax(unrotate(local, 0, 0, thoraxYaw));
          }
          if (value < -900 && holder(patient, headCenter)) {
            value = 1500;
          }
          image.setPixelAsFloat(new VectorUInt32(new long[] {x, y, z}), (float) value);
        }
      }
    }
  }

  private static org.itk.simple.VectorInt64 index(long x, long y, long z) {
    org.itk.simple.VectorInt64 v = new org.itk.simple.VectorInt64();
    v.add(x);
    v.add(y);
    v.add(z);
    return v;
  }

  /** Head in its own frame (mm, origin at the center): skull, brain, a defect and a nose. */
  private static double head(double[] h) {
    double outer = ellipsoid(h, 0, 0, 0, 75, 95, 90);
    double nose = ellipsoid(h, 0, 98, -10, 12, 14, 25);
    if (outer > 1 && nose > 1) {
      return -1000;
    }
    if (ellipsoid(h, 0, 0, 0, 67, 87, 82) <= 1) {
      double v = 35;
      v -= ellipsoid(h, -14, 10, 20, 9, 20, 12) <= 1 ? 30 : 0;
      v -= ellipsoid(h, 18, 18, 22, 7, 12, 10) <= 1 ? 30 : 0;
      v += ellipsoid(h, 30, -40, 30, 8, 8, 8) <= 1 ? 40 : 0;
      v += ellipsoid(h, -35, -30, -20, 10, 10, 10) <= 1 ? 25 : 0;
      return v;
    }
    boolean defect = ellipsoid(h, 40, 40, 60, 25, 25, 25) <= 1;
    if (defect
        && flap != null
        && ellipsoid(h, 40 + flap[0], 40 + flap[1], 60 + flap[2], 23, 23, 23) <= 1) {
      return 1000;
    }
    return defect ? 40 : 1000;
  }

  /** Neck and thorax in a frame turned about the vertical axis relative to the head. */
  private static double thorax(double[] t) {
    boolean neck = t[2] < -80 && t[2] > -170 && t[0] * t[0] + t[1] * t[1] < 55 * 55;
    boolean chest = t[2] <= -170 && t[2] > -400 && ellipsoid(t, 0, 0, t[2], 150, 100, 1e9) <= 1;
    boolean rib = chest && ellipsoid(t, 0, 0, t[2], 138, 88, 1e9) > 1;
    return rib ? 800 : (neck || chest ? 30 : -1000);
  }

  /** A plate behind the head that stays with the scanner, whatever the head does. */
  private static boolean holder(double[] patient, double[] headCenter) {
    double y = patient[1] - headCenter[1];
    return y < -118 && y > -128 && Math.abs(patient[0] - headCenter[0]) < 90;
  }

  private static double ellipsoid(
      double[] p, double cx, double cy, double cz, double a, double b, double c) {
    double dx = (p[0] - cx) / a;
    double dy = (p[1] - cy) / b;
    double dz = (p[2] - cz) / c;
    return dx * dx + dy * dy + dz * dz;
  }

  /** Rotation about X (pitch), Y (roll), then Z (yaw), as the patient to head frame inverse. */
  private static double[] rotate(double[] v, double pitch, double roll, double yaw) {
    double[] a = rx(v, pitch);
    double[] b = ry(a, roll);
    return rz(b, yaw);
  }

  private static double[] unrotate(double[] v, double pitch, double roll, double yaw) {
    return rx(ry(rz(v, -yaw), -roll), -pitch);
  }

  private static double[] rx(double[] v, double t) {
    return new double[] {
      v[0], Math.cos(t) * v[1] - Math.sin(t) * v[2], Math.sin(t) * v[1] + Math.cos(t) * v[2]
    };
  }

  private static double[] ry(double[] v, double t) {
    return new double[] {
      Math.cos(t) * v[0] + Math.sin(t) * v[2], v[1], -Math.sin(t) * v[0] + Math.cos(t) * v[2]
    };
  }

  private static double[] rz(double[] v, double t) {
    return new double[] {
      Math.cos(t) * v[0] - Math.sin(t) * v[1], Math.sin(t) * v[0] + Math.cos(t) * v[1], v[2]
    };
  }

  private static double[] add(double[] a, double[] b) {
    return new double[] {a[0] + b[0], a[1] + b[1], a[2] + b[2]};
  }

  private static double[] subtract(double[] a, double[] b) {
    return new double[] {a[0] - b[0], a[1] - b[1], a[2] - b[2]};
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
}
