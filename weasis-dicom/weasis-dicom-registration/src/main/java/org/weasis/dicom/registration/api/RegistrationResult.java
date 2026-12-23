/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.api;

import java.util.Objects;

/**
 * Immutable result of the 3D rigid registration in the DICOM patient coordinate system (LPS, mm).
 *
 * <p>Direction convention of the homogeneous 4x4 matrices (stored row-major, length = 16):
 *
 * <ul>
 *   <li>{@code fixedToMovingLps4x4}: maps a physical point {@code p_fixed} (mm, LPS) to {@code
 *       p_moving} (mm, LPS). This is the ITK forward matrix used for backward resampling in the
 *       Weasis fusion and MPR planes.
 *   <li>{@code movingToFixedLps4x4}: analytic inverse ({@code p_moving -> p_fixed}), used by the
 *       DICOM {@code FrameOfReferenceTransformationMatrix (3006,00C6)} attribute of Spatial
 *       Registration Storage ({@code 1.2.840.10008.5.1.4.1.1.66.1}).
 * </ul>
 *
 * <p>{@code startDisagreementMm} is the largest distance between the points mapped by two
 * independent registrations of the same pair, or NaN when that check was not run. A large value
 * means the result is unreliable.
 */
public record RegistrationResult(
    double[] fixedToMovingLps4x4,
    double[] movingToFixedLps4x4,
    double finalMetricValue,
    int iterations,
    String stopConditionDescription,
    String fixedSeriesInstanceUid,
    String movingSeriesInstanceUid,
    String fixedFrameOfReferenceUid,
    String movingFrameOfReferenceUid,
    double startDisagreementMm) {

  /** Result without a second-start check ({@code startDisagreementMm} is NaN). */
  public RegistrationResult(
      double[] fixedToMovingLps4x4,
      double[] movingToFixedLps4x4,
      double finalMetricValue,
      int iterations,
      String stopConditionDescription,
      String fixedSeriesInstanceUid,
      String movingSeriesInstanceUid,
      String fixedFrameOfReferenceUid,
      String movingFrameOfReferenceUid) {
    this(
        fixedToMovingLps4x4,
        movingToFixedLps4x4,
        finalMetricValue,
        iterations,
        stopConditionDescription,
        fixedSeriesInstanceUid,
        movingSeriesInstanceUid,
        fixedFrameOfReferenceUid,
        movingFrameOfReferenceUid,
        Double.NaN);
  }

  public RegistrationResult {
    Objects.requireNonNull(fixedToMovingLps4x4, "fixedToMovingLps4x4 must not be null");
    Objects.requireNonNull(movingToFixedLps4x4, "movingToFixedLps4x4 must not be null");
    if (fixedToMovingLps4x4.length != 16 || movingToFixedLps4x4.length != 16) {
      throw new IllegalArgumentException("Homogeneous 4x4 matrices must hold exactly 16 values");
    }
    fixedToMovingLps4x4 = fixedToMovingLps4x4.clone();
    movingToFixedLps4x4 = movingToFixedLps4x4.clone();
  }

  @Override
  public double[] fixedToMovingLps4x4() {
    return fixedToMovingLps4x4.clone();
  }

  @Override
  public double[] movingToFixedLps4x4() {
    return movingToFixedLps4x4.clone();
  }

  /** Maps an LPS point (x, y, z in mm) of the fixed volume into the moving volume. */
  public double[] mapFixedPointToMovingLps(double xMm, double yMm, double zMm) {
    double[] m = fixedToMovingLps4x4;
    return new double[] {
      m[0] * xMm + m[1] * yMm + m[2] * zMm + m[3],
      m[4] * xMm + m[5] * yMm + m[6] * zMm + m[7],
      m[8] * xMm + m[9] * yMm + m[10] * zMm + m[11]
    };
  }
}
