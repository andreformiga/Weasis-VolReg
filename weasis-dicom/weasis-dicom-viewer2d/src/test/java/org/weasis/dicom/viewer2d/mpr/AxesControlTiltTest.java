/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.weasis.dicom.viewer2d.mpr.MprView.Plane;

class AxesControlTiltTest {
  private static final double ANGLE = Math.toRadians(20);

  /** The three planes as the global rotation shows them, without any per-plane offset. */
  private static Matrix3d forward(Quaterniond global, Plane plane) {
    return AxesControl.getDisplayToTexture(global, plane);
  }

  private static Vector3d direction(Matrix3d forward, double x, double y, double z) {
    return forward.transform(new Vector3d(x, y, z)).normalize();
  }

  @ParameterizedTest
  @EnumSource(Plane.class)
  void tiltAroundViewVerticalAxisKeepsThatAxis(Plane plane) {
    Quaterniond global = new Quaterniond().rotateXYZ(0.3, -0.2, 0.5);
    Matrix3d before = forward(global, plane);
    Quaterniond tilted = AxesControl.tilt(global, before, ANGLE, 0);

    Matrix3d after = forward(tilted, plane);
    assertEquals(0.0, direction(before, 0, 1, 0).distance(direction(after, 0, 1, 0)), 1e-9);
    assertEquals(ANGLE, direction(before, 0, 0, 1).angle(direction(after, 0, 0, 1)), 1e-9);
  }

  @ParameterizedTest
  @EnumSource(Plane.class)
  void tiltAroundViewHorizontalAxisKeepsThatAxis(Plane plane) {
    Quaterniond global = new Quaterniond().rotateXYZ(-0.4, 0.1, 0.2);
    Matrix3d before = forward(global, plane);
    Quaterniond tilted = AxesControl.tilt(global, before, 0, ANGLE);

    Matrix3d after = forward(tilted, plane);
    assertEquals(0.0, direction(before, 1, 0, 0).distance(direction(after, 1, 0, 0)), 1e-9);
    assertEquals(ANGLE, direction(before, 0, 0, 1).angle(direction(after, 0, 0, 1)), 1e-9);
  }

  @Test
  void tiltKeepsThePlanesOrthogonal() {
    Quaterniond global = new Quaterniond();
    Quaterniond tilted =
        AxesControl.tilt(global, forward(global, Plane.CORONAL), ANGLE, -ANGLE / 2);
    Vector3d axial = direction(forward(tilted, Plane.AXIAL), 0, 0, 1);
    Vector3d coronal = direction(forward(tilted, Plane.CORONAL), 0, 0, 1);
    Vector3d sagittal = direction(forward(tilted, Plane.SAGITTAL), 0, 0, 1);
    assertEquals(0.0, axial.dot(coronal), 1e-9);
    assertEquals(0.0, axial.dot(sagittal), 1e-9);
    assertEquals(0.0, coronal.dot(sagittal), 1e-9);
  }

  @ParameterizedTest
  @EnumSource(Plane.class)
  void turnInPlaneKeepsTheNormalAndTurnsTheImageAxes(Plane plane) {
    Quaterniond global = new Quaterniond().rotateXYZ(0.3, -0.2, 0.5);
    Matrix3d before = forward(global, plane);
    Quaterniond turned = AxesControl.turnInPlane(global, before, ANGLE);
    Matrix3d after = forward(turned, plane);

    Vector3d normalBefore = direction(before, 0, 0, 1);
    Vector3d normalAfter = direction(after, 0, 0, 1);
    assertEquals(0.0, normalBefore.distance(normalAfter), 1e-9);

    Vector3d xBefore = direction(before, 1, 0, 0);
    Vector3d xAfter = direction(after, 1, 0, 0);
    assertEquals(ANGLE, xBefore.angle(xAfter), 1e-9);
  }
}
