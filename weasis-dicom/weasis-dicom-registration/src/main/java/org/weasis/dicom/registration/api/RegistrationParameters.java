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
 * Settings of the multiresolution 3D rigid registration by Mattes mutual information in the
 * SimpleITK.
 *
 * @param histogramBins number of bins of the Mattes joint histogram (recommended: 50)
 * @param samplingPercentage fraction of voxels sampled at each level, in (0.0, 1.0]
 * @param learningRate initial step of the RegularStepGradientDescent optimizer
 * @param minStep minimum step, the convergence stop criterion
 * @param maxIterations maximum number of iterations per pyramid level
 * @param relaxationFactor step reduction factor when the gradient direction flips (0.0, 1.0)
 * @param shrinkFactors isotropic subsampling factors per level (for example {4, 2, 1})
 * @param smoothingSigmasMm Gaussian sigmas in physical millimeters per level (for example {2.0,
 *     1.0, 0.0})
 * @param alignGeometryCenters if true, initialize from the geometric centers (GEOMETRY); if false,
 *     from the intensity centers of mass (MOMENTS)
 * @param verifyWithSecondStart if true, registers a second time from the other initialization with
 *     another random sampling and reports how much the two results differ
 * @param meanSquares if true, uses the mean squares metric instead of mutual information, which
 *     recovers larger rotations more reliably when both volumes have the same contrast (CT with CT)
 * @param headMask if true, only the largest connected body of the fixed volume above -300 is
 *     sampled, so that a table or head holder fixed to the scanner does not bias the result (CT)
 * @param multiStart if true, tries several initial rotations at a coarse level and runs the
 *     registration from the best ones, which recovers large tilts with mutual information
 */
public record RegistrationParameters(
    int histogramBins,
    double samplingPercentage,
    double learningRate,
    double minStep,
    int maxIterations,
    double relaxationFactor,
    long[] shrinkFactors,
    double[] smoothingSigmasMm,
    boolean alignGeometryCenters,
    boolean verifyWithSecondStart,
    boolean meanSquares,
    boolean headMask,
    boolean multiStart) {

  public RegistrationParameters(
      int histogramBins,
      double samplingPercentage,
      double learningRate,
      double minStep,
      int maxIterations,
      double relaxationFactor,
      long[] shrinkFactors,
      double[] smoothingSigmasMm,
      boolean alignGeometryCenters,
      boolean verifyWithSecondStart,
      boolean meanSquares,
      boolean headMask) {
    this(
        histogramBins,
        samplingPercentage,
        learningRate,
        minStep,
        maxIterations,
        relaxationFactor,
        shrinkFactors,
        smoothingSigmasMm,
        alignGeometryCenters,
        verifyWithSecondStart,
        meanSquares,
        headMask,
        false);
  }

  public RegistrationParameters(
      int histogramBins,
      double samplingPercentage,
      double learningRate,
      double minStep,
      int maxIterations,
      double relaxationFactor,
      long[] shrinkFactors,
      double[] smoothingSigmasMm,
      boolean alignGeometryCenters,
      boolean verifyWithSecondStart,
      boolean meanSquares) {
    this(
        histogramBins,
        samplingPercentage,
        learningRate,
        minStep,
        maxIterations,
        relaxationFactor,
        shrinkFactors,
        smoothingSigmasMm,
        alignGeometryCenters,
        verifyWithSecondStart,
        meanSquares,
        false);
  }

  public RegistrationParameters(
      int histogramBins,
      double samplingPercentage,
      double learningRate,
      double minStep,
      int maxIterations,
      double relaxationFactor,
      long[] shrinkFactors,
      double[] smoothingSigmasMm,
      boolean alignGeometryCenters,
      boolean verifyWithSecondStart) {
    this(
        histogramBins,
        samplingPercentage,
        learningRate,
        minStep,
        maxIterations,
        relaxationFactor,
        shrinkFactors,
        smoothingSigmasMm,
        alignGeometryCenters,
        verifyWithSecondStart,
        false,
        false);
  }

  public RegistrationParameters(
      int histogramBins,
      double samplingPercentage,
      double learningRate,
      double minStep,
      int maxIterations,
      double relaxationFactor,
      long[] shrinkFactors,
      double[] smoothingSigmasMm,
      boolean alignGeometryCenters) {
    this(
        histogramBins,
        samplingPercentage,
        learningRate,
        minStep,
        maxIterations,
        relaxationFactor,
        shrinkFactors,
        smoothingSigmasMm,
        alignGeometryCenters,
        false,
        false,
        false);
  }

  public RegistrationParameters {
    if (histogramBins < 8) {
      throw new IllegalArgumentException("histogramBins must be >= 8");
    }
    if (samplingPercentage <= 0.0 || samplingPercentage > 1.0) {
      throw new IllegalArgumentException("samplingPercentage must be in (0.0, 1.0]");
    }
    Objects.requireNonNull(shrinkFactors, "shrinkFactors must not be null");
    Objects.requireNonNull(smoothingSigmasMm, "smoothingSigmasMm must not be null");
    if (shrinkFactors.length == 0 || shrinkFactors.length != smoothingSigmasMm.length) {
      throw new IllegalArgumentException(
          "shrinkFactors and smoothingSigmasMm must have the same non-zero length");
    }
    shrinkFactors = shrinkFactors.clone();
    smoothingSigmasMm = smoothingSigmasMm.clone();
  }

  /** Default preset for multimodal registration such as CT-MR, PET-MR or MR T1-T2/FLAIR. */
  public static RegistrationParameters multimodalDefaults() {
    return new RegistrationParameters(
        50,
        0.15,
        2.0,
        1.0e-4,
        200,
        0.5,
        new long[] {4L, 2L, 1L},
        new double[] {2.0, 1.0, 0.0},
        true,
        true);
  }
}
