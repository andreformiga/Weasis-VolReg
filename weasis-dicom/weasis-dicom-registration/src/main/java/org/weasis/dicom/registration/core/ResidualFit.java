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

/** Least-squares fit of a common shift and a scale to local residual shifts of the skull. */
final class ResidualFit {

  /**
   * @param commonShift shift that remains at the center of the sectors, in mm
   * @param scale isotropic scale that best explains how the shifts grow with the distance
   * @param axisScale the same scale for each axis separately
   * @param rmsAroundMean spread of the shifts around their mean, in mm
   * @param rmsAfterScale spread that the common shift and the scale leave unexplained, in mm
   */
  record Result(
      double[] commonShift,
      double scale,
      double[] axisScale,
      double rmsAroundMean,
      double rmsAfterScale) {}

  private ResidualFit() {}

  /** Needs at least four sectors; {@code centers} and {@code shifts} are in mm, one row each. */
  static Result fit(double[][] centers, double[][] shifts) {
    int n = centers.length;
    if (n < 4 || shifts.length != n) {
      throw new IllegalArgumentException("At least four sectors are needed");
    }
    double[] meanC = mean(centers);
    double[] meanT = mean(shifts);
    double[] cc = new double[3];
    double[] ct = new double[3];
    double rmsAroundMean = 0;
    for (int i = 0; i < n; i++) {
      for (int k = 0; k < 3; k++) {
        double dc = centers[i][k] - meanC[k];
        double dt = shifts[i][k] - meanT[k];
        cc[k] += dc * dc;
        ct[k] += dc * dt;
        rmsAroundMean += dt * dt;
      }
    }
    double scale = (ct[0] + ct[1] + ct[2]) / (cc[0] + cc[1] + cc[2]);
    double[] axisScale = new double[3];
    double[] commonShift = new double[3];
    for (int k = 0; k < 3; k++) {
      axisScale[k] = cc[k] > 0 ? ct[k] / cc[k] : 0;
      commonShift[k] = meanT[k] - scale * meanC[k];
    }
    double rmsAfterScale = 0;
    for (int i = 0; i < n; i++) {
      for (int k = 0; k < 3; k++) {
        double r = shifts[i][k] - scale * centers[i][k] - commonShift[k];
        rmsAfterScale += r * r;
      }
    }
    return new Result(
        commonShift, scale, axisScale, Math.sqrt(rmsAroundMean / n), Math.sqrt(rmsAfterScale / n));
  }

  private static double[] mean(double[][] rows) {
    double[] m = new double[3];
    for (double[] row : rows) {
      for (int k = 0; k < 3; k++) {
        m[k] += row[k] / rows.length;
      }
    }
    return m;
  }
}
