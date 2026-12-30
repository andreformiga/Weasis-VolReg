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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import org.dcm4che3.data.Tag;
import org.itk.simple.AffineTransform;
import org.itk.simple.CenteredTransformInitializerFilter;
import org.itk.simple.Command;
import org.itk.simple.Euler3DTransform;
import org.itk.simple.EventEnum;
import org.itk.simple.Image;
import org.itk.simple.ImageRegistrationMethod;
import org.itk.simple.InterpolatorEnum;
import org.itk.simple.LabelShapeStatisticsImageFilter;
import org.itk.simple.LabelStatisticsImageFilter;
import org.itk.simple.PhysicalPointImageSource;
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.SimpleITK;
import org.itk.simple.StatisticsImageFilter;
import org.itk.simple.Transform;
import org.itk.simple.TranslationTransform;
import org.itk.simple.VectorDouble;
import org.itk.simple.VectorInt64;
import org.itk.simple.VectorUInt32;
import org.itk.simple.VersorRigid3DTransform;
import org.osgi.service.component.annotations.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.weasis.core.api.media.data.MediaSeries.MEDIA_POSITION;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.codec.TagD;
import org.weasis.dicom.registration.api.RegistrationParameters;
import org.weasis.dicom.registration.api.RegistrationRejectedException;
import org.weasis.dicom.registration.api.RegistrationResult;
import org.weasis.dicom.registration.api.VolumeRegistrationService;

/**
 * OSGi Declarative Services implementation of the 3D rigid registration (6 DOF) with SimpleITK,
 * Mattes mutual information and a multiresolution pyramid.
 *
 * <p>SimpleITK Java API references:
 *
 * <ul>
 *   <li>https://simpleitk.org/doxygen/latest/html/ImageRegistrationMethod1_2ImageRegistrationMethod1_8java-example.html
 *   <li>https://simpleitk.org/doxygen/latest/html/classitk_1_1simple_1_1ImageRegistrationMethod-members.html
 * </ul>
 */
@Component(service = VolumeRegistrationService.class, immediate = false)
public class SimpleItkRigidRegistrationService implements VolumeRegistrationService {

  private static final Logger LOGGER =
      LoggerFactory.getLogger(SimpleItkRigidRegistrationService.class);

  @Override
  public RegistrationResult registerRigid3D(
      DicomSeries fixedSeries,
      DicomSeries movingSeries,
      RegistrationParameters parameters,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {

    Objects.requireNonNull(fixedSeries, "fixedSeries must not be null");
    Objects.requireNonNull(movingSeries, "movingSeries must not be null");
    RegistrationParameters params =
        parameters != null ? parameters : RegistrationParameters.multimodalDefaults();

    checkCancellation(cancelRequested);
    SimpleItkNativeLoader.ensureLoaded();
    RegistrationDiagnostics.enableFile();

    Image fixedImage = null;
    Image movingImage = null;
    try {
      fixedImage = DicomVolumeBuilder.buildFloat32Volume(fixedSeries);
      checkCancellation(cancelRequested);
      movingImage = DicomVolumeBuilder.buildFloat32Volume(movingSeries);
      checkCancellation(cancelRequested);
      if (params.meanSquares()) {
        fixedImage = limitToCtRange(fixedImage);
        movingImage = limitToCtRange(movingImage);
      }
      note("New registration. {}", RegistrationDiagnostics.describe("Fixed", fixedImage));
      note("{}", RegistrationDiagnostics.describe("Moving", movingImage));

      Outcome outcome =
          registerImages(fixedImage, movingImage, params, progressListener, cancelRequested);

      DicomImageElement fixedFirst = fixedSeries.getMedia(MEDIA_POSITION.FIRST, null, null);
      DicomImageElement movingFirst = movingSeries.getMedia(MEDIA_POSITION.FIRST, null, null);

      return new RegistrationResult(
          outcome.fixedToMoving4x4(),
          invertRigidMatrix4x4(outcome.fixedToMoving4x4()),
          outcome.metricValue(),
          outcome.iterations(),
          outcome.stopCondition(),
          TagD.getTagValue(fixedSeries, Tag.SeriesInstanceUID, String.class),
          TagD.getTagValue(movingSeries, Tag.SeriesInstanceUID, String.class),
          TagD.getTagValue(fixedFirst, Tag.FrameOfReferenceUID, String.class),
          TagD.getTagValue(movingFirst, Tag.FrameOfReferenceUID, String.class),
          outcome.startDisagreementMm());
    } finally {
      if (movingImage != null) {
        movingImage.delete();
      }
      if (fixedImage != null) {
        fixedImage.delete();
      }
    }
  }

  /** Air is about -1000 HU and bone stays below 3071: padding and metal must not drive the fit. */
  private static Image limitToCtRange(Image image) {
    Image limited = SimpleITK.clamp(image, PixelIDValueEnum.sitkFloat32, -1024.0, 3071.0);
    image.delete();
    return limited;
  }

  /** Raw outcome of the image registration: matrix Fixed to Moving in LPS mm, row-major. */
  record Outcome(
      double[] fixedToMoving4x4,
      double metricValue,
      int iterations,
      String stopCondition,
      double startDisagreementMm) {}

  /** Smallest share of the fixed head (or volume) that must lie inside the moving volume. */
  static final double MIN_OVERLAP = 0.5;

  /** Registers two SimpleITK images; the caller owns and releases them. */
  static Outcome registerImages(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    long t0 = System.nanoTime();
    Image fixedMask = params.headMask() ? headMask(fixedImage, params) : null;
    logElapsed("Fixed head mask", t0);
    try {
      Outcome outcome =
          registerUnchecked(
              fixedImage, movingImage, params, fixedMask, progressListener, cancelRequested);
      double overlap =
          overlapFraction(fixedImage, movingImage, params, outcome.fixedToMoving4x4(), fixedMask);
      logElapsed("Registration and overlap check", t0);
      checkPlausible(fixedImage, fixedMask, params, outcome);
      note("Overlap of the fixed volume inside the moving one: {}", overlap);
      if (overlap < MIN_OVERLAP) {
        throw new RegistrationRejectedException(
            RegistrationRejectedException.Reason.LOW_OVERLAP,
            overlap,
            String.format(
                "The registered volumes overlap only %.0f %% of the fixed volume", 100 * overlap));
      }
      return outcome;
    } finally {
      if (fixedMask != null) {
        fixedMask.delete();
      }
    }
  }

  private static void note(String format, Object... args) {
    RegistrationDiagnostics.note(LOGGER, format, args);
  }

  private static void logElapsed(String step, long startNanos) {
    note("{} took {} s since the start", step, (System.nanoTime() - startNanos) / 1.0e9);
  }

  /** Highest ratio of the final mean squares to the intensity variance of a plausible match. */
  static final double MAX_NORMALIZED_ERROR = 0.8;

  /**
   * Mean squares between unrelated volumes is about twice the intensity variance; a registration
   * whose error is close to that has not found the anatomy.
   */
  private static void checkPlausible(
      Image fixedImage, Image fixedMask, RegistrationParameters params, Outcome outcome) {
    if (!params.meanSquares()) {
      return;
    }
    double ratio = outcome.metricValue() / intensityVariance(fixedImage, fixedMask);
    note("Final mean squares over the intensity variance: {}", ratio);
    if (!isPlausible(ratio)) {
      throw new RegistrationRejectedException(
          RegistrationRejectedException.Reason.POOR_MATCH,
          ratio,
          String.format("The volumes do not match after registration (error ratio %.2f)", ratio));
    }
  }

  static boolean isPlausible(double normalizedError) {
    return normalizedError <= MAX_NORMALIZED_ERROR;
  }

  /** Variance of the image inside the mask (the whole image without a mask). */
  static double intensityVariance(Image image, Image mask) {
    if (mask == null) {
      StatisticsImageFilter stats = new StatisticsImageFilter();
      try {
        stats.execute(image);
        return stats.getVariance();
      } finally {
        stats.delete();
      }
    }
    LabelStatisticsImageFilter stats = new LabelStatisticsImageFilter();
    try {
      stats.execute(image, mask);
      return stats.getVariance(1);
    } finally {
      stats.delete();
    }
  }

  /** True when the pair is searched from many rotations on the cranium (CT with CT). */
  static boolean usesCraniumSearch(RegistrationParameters params) {
    return params.meanSquares() && params.headMask();
  }

  private static Image headMask(Image image, RegistrationParameters params) {
    return usesCraniumSearch(params) ? craniumMask(image) : largestBodyMask(image);
  }

  static double overlapFraction(
      Image fixedImage, Image movingImage, RegistrationParameters params, double[] m) {
    return overlapFraction(fixedImage, movingImage, params, m, null);
  }

  /**
   * Share of the fixed head mask (or of the whole fixed volume) that maps inside the moving one.
   */
  static double overlapFraction(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      double[] m,
      Image fixedMask) {
    Image fixedCoarse = null;
    Image onesMoving = null;
    Image mask = null;
    Image maskCoarse = null;
    AffineTransform tx = null;
    try {
      fixedCoarse = SimpleITK.shrink(fixedImage, new VectorUInt32(new long[] {4, 4, 4}));
      Image zero = SimpleITK.multiply(movingImage, 0.0);
      onesMoving = SimpleITK.add(zero, 1.0);
      zero.delete();
      tx = new AffineTransform(3);
      tx.setMatrix(
          new VectorDouble(new double[] {m[0], m[1], m[2], m[4], m[5], m[6], m[8], m[9], m[10]}));
      tx.setTranslation(new VectorDouble(new double[] {m[3], m[7], m[11]}));
      if (params.headMask()) {
        mask = fixedMask != null ? fixedMask : headMask(fixedImage, params);
        maskCoarse =
            SimpleITK.cast(
                SimpleITK.shrink(mask, new VectorUInt32(new long[] {4, 4, 4})),
                PixelIDValueEnum.sitkFloat32);
      } else {
        // Foreground of the fixed volume: the voxels above the Otsu threshold
        Image foreground = SimpleITK.otsuThreshold(fixedCoarse, (short) 0, (short) 1);
        maskCoarse = SimpleITK.cast(foreground, PixelIDValueEnum.sitkFloat32);
        foreground.delete();
      }
      return insideFraction(maskCoarse, onesMoving, tx);
    } finally {
      for (var image : new Image[] {fixedCoarse, onesMoving, maskCoarse}) {
        if (image != null) {
          image.delete();
        }
      }
      if (mask != null && mask != fixedMask) {
        mask.delete();
      }
      if (tx != null) {
        tx.delete();
      }
    }
  }

  /** Share of the mask (a float image) whose voxels map, through tx, inside the ones image. */
  private static double insideFraction(Image maskCoarse, Image onesMoving, Transform tx) {
    StatisticsImageFilter stats = new StatisticsImageFilter();
    Image inside = null;
    Image weighted = null;
    try {
      stats.execute(maskCoarse);
      double total = stats.getSum();
      if (total <= 0) {
        return 1.0;
      }
      inside =
          SimpleITK.resample(onesMoving, maskCoarse, tx, InterpolatorEnum.sitkNearestNeighbor, 0.0);
      weighted =
          SimpleITK.multiply(SimpleITK.cast(inside, PixelIDValueEnum.sitkFloat32), maskCoarse);
      stats.execute(weighted);
      return stats.getSum() / total;
    } finally {
      stats.delete();
      for (var image : new Image[] {inside, weighted}) {
        if (image != null) {
          image.delete();
        }
      }
    }
  }

  private static Outcome registerUnchecked(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      Image fixedMask,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    if (usesCraniumSearch(params)) {
      return craniumSearch(
          fixedImage, movingImage, params, fixedMask, progressListener, cancelRequested);
    }
    if (!params.verifyWithSecondStart()) {
      return firstStart(
          fixedImage, movingImage, params, fixedMask, progressListener, cancelRequested);
    }
    Outcome first =
        firstStart(
            fixedImage,
            movingImage,
            params,
            fixedMask,
            progress -> reportProgress(progressListener, progress / 2),
            cancelRequested);
    Outcome second =
        registerFrom(
            fixedImage,
            movingImage,
            params,
            !params.alignGeometryCenters(),
            2,
            null,
            null,
            fixedMask,
            progress -> reportProgress(progressListener, 0.5 + progress / 2),
            cancelRequested);
    double disagreement =
        maxDisplacementMm(
            probePoints(fixedImage), first.fixedToMoving4x4(), second.fixedToMoving4x4());
    note("Two independent starts differ by up to {} mm", String.format("%.2f", disagreement));
    // A start can end in a wrong local optimum (for example when the two volumes overlap little
    // at the geometric centers): the lower metric is the better alignment.
    Outcome best = second.metricValue() < first.metricValue() ? second : first;
    return new Outcome(
        best.fixedToMoving4x4(),
        best.metricValue(),
        best.iterations(),
        best.stopCondition(),
        disagreement);
  }

  private static Outcome firstStart(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      Image fixedMask,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    if (!params.multiStart()) {
      return registerFrom(
          fixedImage,
          movingImage,
          params,
          params.alignGeometryCenters(),
          1,
          null,
          null,
          fixedMask,
          progressListener,
          cancelRequested);
    }
    return bestOfRotations(
        fixedImage, movingImage, params, fixedMask, progressListener, cancelRequested);
  }

  /** Candidate initial rotations: pitch about X and yaw about Z, in degrees. */
  private static final double[] PITCH_DEG = {-20, -10, 0, 10, 20};

  private static final double[] YAW_DEG = {-10, 0, 10};
  private static final int MULTI_START_RUNS = 3;

  /**
   * Scores initial rotations at a coarse level, registers from the best ones and keeps the result
   * with the best metric.
   */
  private static Outcome bestOfRotations(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      Image fixedMask,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    List<double[]> ranked = rankRotations(fixedImage, movingImage, params, fixedMask);
    Outcome best = null;
    for (int i = 0; i < ranked.size(); i++) {
      double base = (double) i / ranked.size();
      double[] rotation = ranked.get(i);
      Outcome outcome =
          registerFrom(
              fixedImage,
              movingImage,
              params,
              params.alignGeometryCenters(),
              1,
              rotation,
              null,
              fixedMask,
              progress -> reportProgress(progressListener, base + progress / ranked.size()),
              cancelRequested);
      note(
          "Start with pitch {} and yaw {} degrees ended with metric {}",
          Math.round(Math.toDegrees(rotation[0])),
          Math.round(Math.toDegrees(rotation[2])),
          outcome.metricValue());
      if (best == null || outcome.metricValue() < best.metricValue()) {
        best = outcome;
      }
    }
    return best;
  }

  private static List<double[]> rankRotations(
      Image fixedImage, Image movingImage, RegistrationParameters params, Image fixedMask) {
    Image fixedCoarse = null;
    Image movingCoarse = null;
    Image mask = null;
    Image maskCoarse = null;
    Transform centered = null;
    try {
      fixedCoarse = coarse(fixedImage);
      movingCoarse = coarse(movingImage);
      if (params.headMask()) {
        mask = fixedMask != null ? fixedMask : largestBodyMask(fixedImage);
        maskCoarse = SimpleITK.shrink(mask, new VectorUInt32(new long[] {4, 4, 4}));
      }
      centered =
          SimpleITK.centeredTransformInitializer(
              fixedImage,
              movingImage,
              new VersorRigid3DTransform(),
              params.alignGeometryCenters()
                  ? CenteredTransformInitializerFilter.OperationModeType.GEOMETRY
                  : CenteredTransformInitializerFilter.OperationModeType.MOMENTS);
      List<double[]> candidates = new ArrayList<>();
      List<Double> scores = new ArrayList<>();
      for (double pitch : PITCH_DEG) {
        for (double yaw : YAW_DEG) {
          double[] rotation = {Math.toRadians(pitch), 0.0, Math.toRadians(yaw)};
          candidates.add(rotation);
          VersorRigid3DTransform tx = new VersorRigid3DTransform(centered);
          try {
            applyRotation(tx, rotation);
            scores.add(rotationScore(fixedCoarse, movingCoarse, maskCoarse, tx, params));
          } finally {
            tx.delete();
          }
        }
      }
      List<double[]> ranked = new ArrayList<>(candidates);
      ranked.sort(Comparator.comparingDouble(c -> scores.get(candidates.indexOf(c))));
      return ranked.subList(0, Math.min(MULTI_START_RUNS, ranked.size()));
    } finally {
      for (var image : new Image[] {fixedCoarse, movingCoarse, maskCoarse}) {
        if (image != null) {
          image.delete();
        }
      }
      if (mask != null && mask != fixedMask) {
        mask.delete();
      }
      if (centered != null) {
        centered.delete();
      }
    }
  }

  private static Image coarse(Image image) {
    Image smoothed = SimpleITK.smoothingRecursiveGaussian(image, 2.0);
    try {
      return SimpleITK.shrink(smoothed, new VectorUInt32(new long[] {4, 4, 4}));
    } finally {
      smoothed.delete();
    }
  }

  private static double rotationScore(
      Image fixedCoarse,
      Image movingCoarse,
      Image maskCoarse,
      VersorRigid3DTransform tx,
      RegistrationParameters params) {
    ImageRegistrationMethod method = new ImageRegistrationMethod();
    try {
      if (params.meanSquares()) {
        method.setMetricAsMeanSquares();
      } else {
        method.setMetricAsMattesMutualInformation(params.histogramBins());
      }
      method.setMetricSamplingStrategy(ImageRegistrationMethod.MetricSamplingStrategyType.NONE);
      if (maskCoarse != null) {
        method.setMetricFixedMask(maskCoarse);
      }
      method.setInterpolator(InterpolatorEnum.sitkLinear);
      method.setInitialTransform(tx, false);
      return method.metricEvaluate(fixedCoarse, movingCoarse);
    } finally {
      method.delete();
    }
  }

  /** Replaces the rotation of the transform by Euler angles (X, Y, Z) about its own center. */
  private static void applyRotation(VersorRigid3DTransform tx, double[] eulerRad) {
    Euler3DTransform euler = new Euler3DTransform();
    try {
      euler.setCenter(tx.getFixedParameters());
      euler.setRotation(eulerRad[0], eulerRad[1], eulerRad[2]);
      tx.setMatrix(euler.getMatrix());
    } finally {
      euler.delete();
    }
  }

  private static void reportProgress(DoubleConsumer listener, double progress) {
    if (listener != null) {
      listener.accept(Math.min(0.99, progress));
    }
  }

  /** The eight points at 20 % and 80 % of the fixed volume in each direction, in LPS mm. */
  private static double[][] probePoints(Image image) {
    VectorUInt32 size = image.getSize();
    double[][] points = new double[8][];
    for (int i = 0; i < 8; i++) {
      VectorInt64 index = new VectorInt64();
      for (int axis = 0; axis < 3; axis++) {
        boolean high = (i >> axis & 1) == 1;
        index.add(Math.round(size.get(axis) * (high ? 0.8 : 0.2)));
      }
      VectorDouble p = image.transformIndexToPhysicalPoint(index);
      points[i] = new double[] {p.get(0), p.get(1), p.get(2)};
    }
    return points;
  }

  /** Largest distance between the images of the points under two row-major 4x4 matrices. */
  static double maxDisplacementMm(double[][] points, double[] a, double[] b) {
    double max = 0;
    for (double[] p : points) {
      double[] pa = apply(a, p);
      double[] pb = apply(b, p);
      max =
          Math.max(
              max,
              Math.sqrt(
                  Math.pow(pa[0] - pb[0], 2)
                      + Math.pow(pa[1] - pb[1], 2)
                      + Math.pow(pa[2] - pb[2], 2)));
    }
    return max;
  }

  private static double[] apply(double[] m, double[] p) {
    return new double[] {
      m[0] * p[0] + m[1] * p[1] + m[2] * p[2] + m[3],
      m[4] * p[0] + m[5] * p[1] + m[6] * p[2] + m[7],
      m[8] * p[0] + m[9] * p[1] + m[10] * p[2] + m[11]
    };
  }

  /** Height of the cranium slab below the top of the head, in mm (skull, without the thorax). */
  private static final double CRANIUM_HEIGHT_MM = 180;

  /** Candidate rotations of the cranium search, in degrees: yaw about the vertical axis. */
  private static final double[] CRANIUM_YAW_DEG = {
    -90, -75, -60, -45, -30, -15, 0, 15, 30, 45, 60, 75, 90
  };

  /** Candidate tilts about the two horizontal axes, in degrees. */
  private static final double[] CRANIUM_TILT_DEG = {-30, -15, 0, 15, 30};

  /** Minimum angular distance (degrees, per axis) between two starts that are both tried. */
  private static final double DISTINCT_START_DEG = 20;

  /** Voxel size, in mm, of the images that score the candidate rotations. */
  private static final double SCORE_VOXEL_MM = 6;

  private static VectorUInt32 scoringFactors(Image image) {
    VectorDouble spacing = image.getSpacing();
    long[] factors = new long[3];
    for (int i = 0; i < 3; i++) {
      factors[i] = Math.max(1, Math.round(SCORE_VOXEL_MM / spacing.get(i)));
    }
    return new VectorUInt32(factors);
  }

  private static Image scoringImage(Image image, VectorUInt32 factors) {
    Image smoothed = SimpleITK.smoothingRecursiveGaussian(image, SCORE_VOXEL_MM / 2);
    try {
      return SimpleITK.shrink(smoothed, factors);
    } finally {
      smoothed.delete();
    }
  }

  /** Iteration cap of the coarse refinement of each candidate pose. */
  private static final int COARSE_ITERATIONS = 250;

  /** Poses of the first levels closer than this are the same optimum, not a disagreement. */
  private static final double SAME_OPTIMUM_MM = 8;

  /** A runner-up this close to the best metric (relative) makes the result ambiguous. */
  private static final double AMBIGUOUS_METRIC_RATIO = 0.1;

  /** Rotation (row-major 3x3) about a center, then translation: a start of the cranium search. */
  private record CraniumStart(double[] center, double[] translation, double[] matrix) {

    VersorRigid3DTransform toTransform() {
      VersorRigid3DTransform tx = new VersorRigid3DTransform();
      tx.setCenter(new VectorDouble(center));
      tx.setMatrix(new VectorDouble(matrix));
      tx.setTranslation(new VectorDouble(translation));
      return tx;
    }

    /** The start that reproduces a row-major 4x4 Fixed to Moving matrix. */
    static CraniumStart fromMatrix4x4(double[] center, double[] m) {
      double[] r = {m[0], m[1], m[2], m[4], m[5], m[6], m[8], m[9], m[10]};
      double[] t = new double[3];
      for (int i = 0; i < 3; i++) {
        t[i] =
            m[4 * i + 3]
                + r[3 * i] * center[0]
                + r[3 * i + 1] * center[1]
                + r[3 * i + 2] * center[2]
                - center[i];
      }
      return new CraniumStart(center, t, r);
    }
  }

  /** A start with the Euler angles (X, Y, Z, radians) it was built from and its coarse score. */
  private record Candidate(CraniumStart start, double[] anglesRad, double score) {}

  private static double[] eulerMatrix(double[] anglesRad) {
    Euler3DTransform euler = new Euler3DTransform();
    try {
      euler.setRotation(anglesRad[0], anglesRad[1], anglesRad[2]);
      VectorDouble m = euler.getMatrix();
      double[] out = new double[9];
      for (int i = 0; i < 9; i++) {
        out[i] = m.get(i);
      }
      return out;
    } finally {
      euler.delete();
    }
  }

  /**
   * The largest body region reduced to the top {@link #CRANIUM_HEIGHT_MM} mm of the head (patient
   * superior direction), so that the neck, the thorax and the head holder do not drive the match.
   */
  static Image craniumMask(Image image) {
    Image body = largestBodyMask(image);
    Image small = SimpleITK.shrink(body, new VectorUInt32(new long[] {4, 4, 4}));
    PhysicalPointImageSource source = new PhysicalPointImageSource();
    LabelStatisticsImageFilter stats = new LabelStatisticsImageFilter();
    Image points = null;
    Image z = null;
    Image upper = null;
    Image slab = null;
    Transform identity = null;
    try {
      source.setReferenceImage(small);
      points = source.execute();
      z = SimpleITK.vectorIndexSelectionCast(points, 2, PixelIDValueEnum.sitkFloat32);
      stats.execute(z, small);
      upper = SimpleITK.greater(z, stats.getMaximum(1) - CRANIUM_HEIGHT_MM);
      identity = new TranslationTransform(3);
      slab = SimpleITK.resample(upper, body, identity, InterpolatorEnum.sitkNearestNeighbor, 0.0);
      return SimpleITK.and(body, slab);
    } finally {
      source.delete();
      stats.delete();
      for (var item : new Image[] {body, small, points, z, upper, slab}) {
        if (item != null) {
          item.delete();
        }
      }
      if (identity != null) {
        identity.delete();
      }
    }
  }

  private static double[] centroid(Image mask) {
    LabelShapeStatisticsImageFilter shape = new LabelShapeStatisticsImageFilter();
    try {
      shape.execute(mask);
      VectorDouble c = shape.getCentroid(1);
      return new double[] {c.get(0), c.get(1), c.get(2)};
    } finally {
      shape.delete();
    }
  }

  /**
   * Tries rotations of up to 90 degrees about the vertical axis and 30 degrees about the other two,
   * after matching the centroids of the two crania. The best distinct poses are refined on the
   * coarse levels only, then the winner (lowest metric) on the fine ones. A runner-up with a
   * similar metric but another pose is reported as a disagreement.
   */
  private static Outcome craniumSearch(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      Image fixedMask,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    long t0 = System.nanoTime();
    double[] center = centroid(fixedMask);
    List<CraniumStart> starts =
        rankCraniumStarts(fixedImage, movingImage, params, fixedMask, center);
    logElapsed("Cranium rotation search", t0);
    RegistrationParameters coarseParams = coarseLevels(params);
    List<Outcome> outcomes = new ArrayList<>();
    for (int i = 0; i < starts.size(); i++) {
      double base = 0.5 * i / starts.size();
      Outcome outcome =
          registerFrom(
              fixedImage,
              movingImage,
              coarseParams,
              true,
              1,
              null,
              starts.get(i),
              fixedMask,
              progress -> reportProgress(progressListener, base + 0.5 * progress / starts.size()),
              cancelRequested);
      note("Cranium start {} ended with coarse metric {}", i + 1, outcome.metricValue());
      logElapsed("Cranium start " + (i + 1), t0);
      outcomes.add(outcome);
    }
    Outcome best = Collections.min(outcomes, Comparator.comparingDouble(Outcome::metricValue));
    double disagreement = ambiguityMm(fixedImage, outcomes, best);
    note("Best cranium start differs by up to {} mm from similar ones", disagreement);
    Outcome refined =
        registerFrom(
            fixedImage,
            movingImage,
            fineLevels(params),
            true,
            1,
            null,
            CraniumStart.fromMatrix4x4(center, best.fixedToMoving4x4()),
            fixedMask,
            progress -> reportProgress(progressListener, 0.5 + 0.5 * progress),
            cancelRequested);
    logElapsed("Cranium refinement", t0);
    refined =
        refineOnBone(fixedImage, movingImage, params, fixedMask, center, refined, cancelRequested);
    logElapsed("Bone refinement", t0);
    return new Outcome(
        refined.fixedToMoving4x4(),
        refined.metricValue(),
        refined.iterations(),
        refined.stopCondition(),
        disagreement);
  }

  /** Soft tissue and the displaced flap are flattened: only the bone edges drive this last fit. */
  static final double BONE_FLOOR_HU = 0.0;

  static final double BONE_CEILING_HU = 600.0;
  static final double BONE_THRESHOLD_HU = 250.0;
  static final double BONE_BAND_MM = 4.0;

  /** A bone fit that moves the pose further than this has locked onto something else. */
  static final double MAX_BONE_SHIFT_MM = 3.0;

  /** Tighter than the general stop: the bone edges are sharp and the step shrinks in noise. */
  static final double BONE_MIN_STEP = 1.0e-6;

  /**
   * Last stage of the cranium search: mean squares on the images clamped to a bone range, over a
   * band around the fixed bone, so that the window, the kernel and the soft tissue changes (clot,
   * edema, scalp) weigh less than the skull itself. Keeps the previous pose if the fit moves it too
   * far.
   */
  private static Outcome refineOnBone(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      Image fixedMask,
      double[] center,
      Outcome previous,
      BooleanSupplier cancelRequested) {
    Image fixedBone = null;
    Image movingBone = null;
    Image bone = null;
    Image band = null;
    Image boneMask = null;
    try {
      fixedBone =
          SimpleITK.clamp(fixedImage, PixelIDValueEnum.sitkFloat32, BONE_FLOOR_HU, BONE_CEILING_HU);
      movingBone =
          SimpleITK.clamp(
              movingImage, PixelIDValueEnum.sitkFloat32, BONE_FLOOR_HU, BONE_CEILING_HU);
      bone = SimpleITK.greater(fixedImage, BONE_THRESHOLD_HU);
      VectorDouble spacing = fixedImage.getSpacing();
      VectorUInt32 radius = new VectorUInt32();
      for (int i = 0; i < 3; i++) {
        radius.add(Math.max(1, Math.round(BONE_BAND_MM / spacing.get(i))));
      }
      band = SimpleITK.binaryDilate(bone, radius);
      boneMask = SimpleITK.and(band, fixedMask);
      Outcome bonePose =
          registerFrom(
              fixedBone,
              movingBone,
              withMinStep(fineLevels(params), BONE_MIN_STEP),
              true,
              1,
              null,
              CraniumStart.fromMatrix4x4(center, previous.fixedToMoving4x4()),
              boneMask,
              null,
              cancelRequested);
      double moved =
          maxDisplacementMm(
              probePoints(fixedImage), previous.fixedToMoving4x4(), bonePose.fixedToMoving4x4());
      note(
          "Bone refinement moved the pose by up to {} mm, bone-range mean squares {}",
          String.format("%.2f", moved),
          String.format("%.2f", bonePose.metricValue()));
      if (moved > MAX_BONE_SHIFT_MM) {
        note("Bone refinement rejected: the shift exceeds {} mm", MAX_BONE_SHIFT_MM);
        return previous;
      }
      logResidualMap(
          fixedBone, movingBone, boneMask, center, bonePose.fixedToMoving4x4(), cancelRequested);
      return new Outcome(
          bonePose.fixedToMoving4x4(),
          previous.metricValue(),
          previous.iterations() + bonePose.iterations(),
          bonePose.stopCondition(),
          previous.startDisagreementMm());
    } finally {
      for (var item : new Image[] {fixedBone, movingBone, bone, band, boneMask}) {
        if (item != null) {
          item.delete();
        }
      }
    }
  }

  /** Numbers only, to see afterwards whether a visible step is global, local or a scale. */
  private static void logResidualMap(
      Image fixedBone,
      Image movingBone,
      Image boneMask,
      double[] center,
      double[] pose,
      BooleanSupplier cancelRequested) {
    long t0 = System.nanoTime();
    try {
      ResidualMap.Result map =
          ResidualMap.measure(fixedBone, movingBone, boneMask, center, pose, cancelRequested);
      if (map == null) {
        note("Residual map: not enough bone to split the skull in sectors");
        return;
      }
      for (ResidualMap.Sector s : map.sectors()) {
        note(
            "Residual map {}: bone voxels {}, offset of the registered series ({}, {}, {}) mm,"
                + " length {} mm",
            s.name(),
            s.voxels(),
            mm(s.offset()[0]),
            mm(s.offset()[1]),
            mm(s.offset()[2]),
            mm(
                Math.sqrt(
                    s.offset()[0] * s.offset()[0]
                        + s.offset()[1] * s.offset()[1]
                        + s.offset()[2] * s.offset()[2])));
      }
      ResidualFit.Result fit = map.fit();
      note(
          "Residual map fit: common offset ({}, {}, {}) mm, scale {} % (x {} %, y {} %, z {} %),"
              + " spread around the mean {} mm, unexplained after the scale {} mm",
          mm(fit.commonShift()[0]),
          mm(fit.commonShift()[1]),
          mm(fit.commonShift()[2]),
          mm(100 * fit.scale()),
          mm(100 * fit.axisScale()[0]),
          mm(100 * fit.axisScale()[1]),
          mm(100 * fit.axisScale()[2]),
          mm(fit.rmsAroundMean()),
          mm(fit.rmsAfterScale()));
    } catch (RuntimeException e) {
      LOGGER.warn("Residual map skipped", e);
    }
    note("Residual map took {} s", mm((System.nanoTime() - t0) / 1.0e9));
  }

  private static String mm(double value) {
    return String.format(java.util.Locale.ROOT, "%.2f", value);
  }

  /** Largest pose difference between the best outcome and the ones with a similar metric. */
  private static double ambiguityMm(Image fixedImage, List<Outcome> outcomes, Outcome best) {
    double limit = best.metricValue() + AMBIGUOUS_METRIC_RATIO * Math.abs(best.metricValue());
    double[][] probes = probePoints(fixedImage);
    double disagreement = 0;
    for (Outcome other : outcomes) {
      if (other != best && other.metricValue() <= limit) {
        double mm = maxDisplacementMm(probes, best.fixedToMoving4x4(), other.fixedToMoving4x4());
        disagreement = mm >= SAME_OPTIMUM_MM ? Math.max(disagreement, mm) : disagreement;
      }
    }
    return disagreement;
  }

  /** Same parameters on the coarsest pyramid level only, with fewer iterations. */
  private static RegistrationParameters coarseLevels(RegistrationParameters p) {
    return withLevels(
        p,
        Arrays.copyOf(p.shrinkFactors(), 1),
        Arrays.copyOf(p.smoothingSigmasMm(), 1),
        Math.min(p.maxIterations(), COARSE_ITERATIONS));
  }

  /** Same parameters on the last two pyramid levels. */
  private static RegistrationParameters fineLevels(RegistrationParameters p) {
    int n = p.shrinkFactors().length;
    int from = Math.max(0, n - 2);
    return withLevels(
        p,
        Arrays.copyOfRange(p.shrinkFactors(), from, n),
        Arrays.copyOfRange(p.smoothingSigmasMm(), from, n),
        p.maxIterations());
  }

  private static RegistrationParameters withMinStep(RegistrationParameters p, double minStep) {
    return new RegistrationParameters(
        p.histogramBins(),
        p.samplingPercentage(),
        p.learningRate(),
        minStep,
        p.maxIterations(),
        p.relaxationFactor(),
        p.shrinkFactors(),
        p.smoothingSigmasMm(),
        p.alignGeometryCenters(),
        p.verifyWithSecondStart(),
        p.meanSquares(),
        p.headMask(),
        p.multiStart());
  }

  private static RegistrationParameters withLevels(
      RegistrationParameters p, long[] shrink, double[] sigmas, int maxIterations) {
    return new RegistrationParameters(
        p.histogramBins(),
        p.samplingPercentage(),
        p.learningRate(),
        p.minStep(),
        maxIterations,
        p.relaxationFactor(),
        shrink,
        sigmas,
        p.alignGeometryCenters(),
        p.verifyWithSecondStart(),
        p.meanSquares(),
        p.headMask(),
        p.multiStart());
  }

  private static List<CraniumStart> rankCraniumStarts(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      Image fixedMask,
      double[] fixedCenter) {
    long t0 = System.nanoTime();
    Image movingMask = craniumMask(movingImage);
    logElapsed("Moving cranium mask", t0);
    VectorUInt32 fixedFactors = scoringFactors(fixedImage);
    Image fixedCoarse = scoringImage(fixedImage, fixedFactors);
    Image movingCoarse = scoringImage(movingImage, scoringFactors(movingImage));
    logElapsed("Coarse images", t0);
    Image maskCoarse = SimpleITK.shrink(fixedMask, fixedFactors);
    Image maskFloat = SimpleITK.cast(maskCoarse, PixelIDValueEnum.sitkFloat32);
    Image zero = SimpleITK.multiply(movingCoarse, 0.0);
    Image onesMoving = SimpleITK.add(zero, 1.0);
    try {
      double[] movingCenter = centroid(movingMask);
      double[] shift = {
        movingCenter[0] - fixedCenter[0],
        movingCenter[1] - fixedCenter[1],
        movingCenter[2] - fixedCenter[2]
      };
      List<Candidate> all = new ArrayList<>();
      for (double yaw : CRANIUM_YAW_DEG) {
        for (double pitch : CRANIUM_TILT_DEG) {
          for (double roll : CRANIUM_TILT_DEG) {
            double[] angles = {Math.toRadians(pitch), Math.toRadians(roll), Math.toRadians(yaw)};
            CraniumStart start = new CraniumStart(fixedCenter, shift, eulerMatrix(angles));
            VersorRigid3DTransform tx = start.toTransform();
            try {
              double score = rotationScore(fixedCoarse, movingCoarse, maskCoarse, tx, params);
              all.add(new Candidate(start, angles, score));
            } finally {
              tx.delete();
            }
          }
        }
      }
      all.sort(Comparator.comparingDouble(Candidate::score));
      return pickDistinct(all, maskFloat, onesMoving);
    } finally {
      for (var item :
          new Image[] {
            movingMask, fixedCoarse, movingCoarse, maskCoarse, maskFloat, zero, onesMoving
          }) {
        item.delete();
      }
    }
  }

  /**
   * The best-scoring starts, in score order, that overlap the moving volume and differ from each
   * other; when none overlaps, the best scores are kept and the optimizer decides.
   */
  private static List<CraniumStart> pickDistinct(
      List<Candidate> sorted, Image maskFloat, Image onesMoving) {
    List<Candidate> picked = new ArrayList<>();
    for (Candidate candidate : sorted) {
      if (picked.size() == MULTI_START_RUNS) {
        break;
      }
      if (picked.stream().allMatch(p -> distinctRotations(p, candidate))
          && overlaps(candidate, maskFloat, onesMoving)) {
        picked.add(candidate);
      }
    }
    for (Candidate candidate : sorted) {
      if (picked.size() == MULTI_START_RUNS) {
        break;
      }
      if (!picked.contains(candidate)
          && picked.stream().allMatch(p -> distinctRotations(p, candidate))) {
        picked.add(candidate);
      }
    }
    return picked.stream().map(Candidate::start).toList();
  }

  private static boolean overlaps(Candidate candidate, Image maskFloat, Image onesMoving) {
    VersorRigid3DTransform tx = candidate.start().toTransform();
    try {
      return insideFraction(maskFloat, onesMoving, tx) >= MIN_OVERLAP;
    } finally {
      tx.delete();
    }
  }

  private static boolean distinctRotations(Candidate a, Candidate b) {
    for (int axis = 0; axis < 3; axis++) {
      if (Math.abs(Math.toDegrees(a.anglesRad()[axis] - b.anglesRad()[axis]))
          >= DISTINCT_START_DEG) {
        return true;
      }
    }
    return false;
  }

  /** Largest connected region above -300 (the head), without a table or holder apart from it. */
  private static Image largestBodyMask(Image image) {
    Image above = SimpleITK.greater(image, -300.0);
    Image opened =
        SimpleITK.binaryMorphologicalOpening(above, new VectorUInt32(new long[] {2, 2, 2}));
    Image components = SimpleITK.connectedComponent(opened);
    Image largest = SimpleITK.relabelComponent(components);
    Image mask = SimpleITK.binaryThreshold(largest, 1.0, 1.0, (short) 1, (short) 0);
    return SimpleITK.binaryFillhole(mask);
  }

  private static Outcome registerFrom(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      boolean geometryInit,
      long samplingSeed,
      double[] startRotationRad,
      CraniumStart craniumStart,
      Image fixedMask,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    ImageRegistrationMethod registration = null;
    Transform rawCenteredTx = null;
    VersorRigid3DTransform rigidTx = null;
    Command iterationObserver = null;
    Image bodyMask = null;
    try {
      // 1. Center of rotation and initial translation in LPS coordinates
      CenteredTransformInitializerFilter.OperationModeType initMode =
          geometryInit
              ? CenteredTransformInitializerFilter.OperationModeType.GEOMETRY
              : CenteredTransformInitializerFilter.OperationModeType.MOMENTS;

      if (craniumStart != null) {
        rigidTx = craniumStart.toTransform();
      } else {
        rawCenteredTx =
            SimpleITK.centeredTransformInitializer(
                fixedImage, movingImage, new VersorRigid3DTransform(), initMode);
        rigidTx = new VersorRigid3DTransform(rawCenteredTx);
      }
      if (startRotationRad != null) {
        applyRotation(rigidTx, startRotationRad);
      }

      // 2. Mattes mutual information (or mean squares for the same contrast), stochastic sampling
      registration = new ImageRegistrationMethod();
      if (params.meanSquares()) {
        registration.setMetricAsMeanSquares();
      } else {
        registration.setMetricAsMattesMutualInformation(params.histogramBins());
      }
      registration.setMetricSamplingStrategy(
          ImageRegistrationMethod.MetricSamplingStrategyType.RANDOM);
      registration.setMetricSamplingPercentage(params.samplingPercentage(), samplingSeed);
      if (params.headMask()) {
        bodyMask = fixedMask != null ? fixedMask : largestBodyMask(fixedImage);
        registration.setMetricFixedMask(bodyMask);
      }
      registration.setInterpolator(InterpolatorEnum.sitkLinear);

      // 3. RegularStepGradientDescent optimizer with automatic physical scaling (radians vs
      // mm)
      registration.setOptimizerAsRegularStepGradientDescent(
          params.learningRate(),
          params.minStep(),
          params.maxIterations(),
          params.relaxationFactor(),
          1.0e-6,
          ImageRegistrationMethod.EstimateLearningRateType.EachIteration);
      registration.setOptimizerScalesFromPhysicalShift();

      // 4. Multiresolution pyramid (for example shrink 4x -> 2x -> 1x; sigma 2mm -> 1mm -> 0mm)
      registration.setShrinkFactorsPerLevel(new VectorUInt32(params.shrinkFactors()));
      registration.setSmoothingSigmasPerLevel(new VectorDouble(params.smoothingSigmasMm()));
      registration.smoothingSigmasAreSpecifiedInPhysicalUnitsOn();

      // Modifies rigidTx in place to read back the 3x3 matrix, the center and the translation.
      registration.setInitialTransform(rigidTx, true);

      // 5. Iteration observer for progress reporting and cooperative cancellation
      final ImageRegistrationMethod regRef = registration;
      final int totalLevels = params.shrinkFactors().length;
      final int maxIterPerLevel = params.maxIterations();
      iterationObserver =
          new Command() {
            @Override
            public void execute() {
              if (cancelRequested != null && cancelRequested.getAsBoolean()) {
                regRef.stopRegistration();
                return;
              }
              if (progressListener != null) {
                long level = regRef.getCurrentLevel();
                long iter = regRef.getOptimizerIteration();
                double progress =
                    Math.min(
                        0.99,
                        ((double) level + Math.min(1.0, (double) iter / maxIterPerLevel))
                            / totalLevels);
                progressListener.accept(progress);
              }
            }
          };
      registration.addCommand(EventEnum.sitkIterationEvent, iterationObserver);

      // 6. Run the registration on the native ITK threads
      registration.execute(fixedImage, movingImage).delete();
      java.lang.ref.Reference.reachabilityFence(iterationObserver);

      checkCancellation(cancelRequested);

      double[] fixedToMoving4x4 = toHomogeneousMatrix4x4(rigidTx);

      if (progressListener != null) {
        progressListener.accept(1.0);
      }

      double metricValue = registration.getMetricValue();
      int totalIterations = (int) registration.getOptimizerIteration();
      String stopDesc = registration.getOptimizerStopConditionDescription();

      note(
          "3D rigid registration finished: MI={} | iterations={} | condition={}",
          String.format("%.5f", metricValue),
          totalIterations,
          stopDesc);
      note("Fixed to Moving LPS matrix: {}", java.util.Arrays.toString(fixedToMoving4x4));
      return new Outcome(fixedToMoving4x4, metricValue, totalIterations, stopDesc, Double.NaN);
    } finally {
      // Release the native C++ memory deterministically, before the garbage collector
      if (bodyMask != null && bodyMask != fixedMask) {
        bodyMask.delete();
      }
      if (registration != null) {
        registration.delete();
      }
      if (iterationObserver != null) {
        iterationObserver.delete();
      }
      if (rigidTx != null) {
        rigidTx.delete();
      }
      if (rawCenteredTx != null) {
        rawCenteredTx.delete();
      }
    }
  }

  private static void checkCancellation(BooleanSupplier cancelRequested) {
    if (cancelRequested != null && cancelRequested.getAsBoolean()) {
      throw new java.util.concurrent.CancellationException("Registration canceled");
    }
  }

  /**
   * Converts a {@link VersorRigid3DTransform} (which rotates around {@code center}: {@code p' = R *
   * (p - c) + c + t = R * p + (t + c - R * c)}) into a row-major homogeneous 4x4 matrix.
   */
  public static double[] toHomogeneousMatrix4x4(VersorRigid3DTransform tx) {
    VectorDouble r = tx.getMatrix(); // 9 elementos row-major (3x3)
    VectorDouble c = tx.getCenter(); // 3 elementos (cx, cy, cz)
    VectorDouble t = tx.getTranslation(); // 3 elementos (tx, ty, tz)

    double r00 = r.get(0), r01 = r.get(1), r02 = r.get(2);
    double r10 = r.get(3), r11 = r.get(4), r12 = r.get(5);
    double r20 = r.get(6), r21 = r.get(7), r22 = r.get(8);

    double cx = c.get(0), cy = c.get(1), cz = c.get(2);
    double txMm = t.get(0), tyMm = t.get(1), tzMm = t.get(2);

    double ox = txMm + cx - (r00 * cx + r01 * cy + r02 * cz);
    double oy = tyMm + cy - (r10 * cx + r11 * cy + r12 * cz);
    double oz = tzMm + cz - (r20 * cx + r21 * cy + r22 * cz);

    return new double[] {
      r00, r01, r02, ox, r10, r11, r12, oy, r20, r21, r22, oz, 0.0, 0.0, 0.0, 1.0
    };
  }

  /**
   * Computes the exact inverse of an orthonormal rigid 4x4 transform ({@code R^-1 = R^T}, {@code
   * o^-1 = -R^T * o}), usada no DICOM Spatial Registration Storage (Moving -> Fixed).
   */
  public static double[] invertRigidMatrix4x4(double[] m) {
    double r00 = m[0], r01 = m[1], r02 = m[2], ox = m[3];
    double r10 = m[4], r11 = m[5], r12 = m[6], oy = m[7];
    double r20 = m[8], r21 = m[9], r22 = m[10], oz = m[11];

    double invOx = -(r00 * ox + r10 * oy + r20 * oz);
    double invOy = -(r01 * ox + r11 * oy + r21 * oz);
    double invOz = -(r02 * ox + r12 * oy + r22 * oz);

    return new double[] {
      r00, r10, r20, invOx, r01, r11, r21, invOy, r02, r12, r22, invOz, 0.0, 0.0, 0.0, 1.0
    };
  }
}
