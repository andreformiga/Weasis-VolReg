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
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.SimpleITK;
import org.itk.simple.StatisticsImageFilter;
import org.itk.simple.Transform;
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

    Image fixedImage = null;
    Image movingImage = null;
    try {
      fixedImage = DicomVolumeBuilder.buildFloat32Volume(fixedSeries);
      checkCancellation(cancelRequested);
      movingImage = DicomVolumeBuilder.buildFloat32Volume(movingSeries);
      checkCancellation(cancelRequested);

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
    Outcome outcome =
        registerUnchecked(fixedImage, movingImage, params, progressListener, cancelRequested);
    double overlap = overlapFraction(fixedImage, movingImage, params, outcome.fixedToMoving4x4());
    LOGGER.info("Overlap of the fixed volume inside the moving one: {}", overlap);
    if (overlap < MIN_OVERLAP) {
      throw new IllegalStateException(
          String.format(
              "The registered volumes overlap only %.0f %% of the fixed volume", 100 * overlap));
    }
    return outcome;
  }

  /**
   * Share of the fixed head mask (or of the whole fixed volume) that maps inside the moving one.
   */
  static double overlapFraction(
      Image fixedImage, Image movingImage, RegistrationParameters params, double[] m) {
    Image fixedCoarse = null;
    Image onesMoving = null;
    Image inside = null;
    Image mask = null;
    Image maskCoarse = null;
    Image weighted = null;
    AffineTransform tx = null;
    StatisticsImageFilter stats = new StatisticsImageFilter();
    try {
      fixedCoarse = SimpleITK.shrink(fixedImage, new VectorUInt32(new long[] {4, 4, 4}));
      Image zero = SimpleITK.multiply(movingImage, 0.0);
      onesMoving = SimpleITK.add(zero, 1.0);
      zero.delete();
      tx = new AffineTransform(3);
      tx.setMatrix(
          new VectorDouble(new double[] {m[0], m[1], m[2], m[4], m[5], m[6], m[8], m[9], m[10]}));
      tx.setTranslation(new VectorDouble(new double[] {m[3], m[7], m[11]}));
      inside =
          SimpleITK.resample(
              onesMoving, fixedCoarse, tx, InterpolatorEnum.sitkNearestNeighbor, 0.0);
      if (params.headMask()) {
        mask = largestBodyMask(fixedImage);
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
      stats.execute(maskCoarse);
      double total = stats.getSum();
      weighted =
          SimpleITK.multiply(SimpleITK.cast(inside, PixelIDValueEnum.sitkFloat32), maskCoarse);
      stats.execute(weighted);
      return total <= 0 ? 1.0 : stats.getSum() / total;
    } finally {
      stats.delete();
      for (var image : new Image[] {fixedCoarse, onesMoving, inside, mask, maskCoarse, weighted}) {
        if (image != null) {
          image.delete();
        }
      }
      if (tx != null) {
        tx.delete();
      }
    }
  }

  private static Outcome registerUnchecked(
      Image fixedImage,
      Image movingImage,
      RegistrationParameters params,
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    if (!params.verifyWithSecondStart()) {
      return firstStart(fixedImage, movingImage, params, progressListener, cancelRequested);
    }
    Outcome first =
        firstStart(
            fixedImage,
            movingImage,
            params,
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
            progress -> reportProgress(progressListener, 0.5 + progress / 2),
            cancelRequested);
    double disagreement =
        maxDisplacementMm(
            probePoints(fixedImage), first.fixedToMoving4x4(), second.fixedToMoving4x4());
    LOGGER.info(
        "Two independent starts differ by up to {} mm", String.format("%.2f", disagreement));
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
          progressListener,
          cancelRequested);
    }
    return bestOfRotations(fixedImage, movingImage, params, progressListener, cancelRequested);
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
      DoubleConsumer progressListener,
      BooleanSupplier cancelRequested) {
    List<double[]> ranked = rankRotations(fixedImage, movingImage, params);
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
              progress -> reportProgress(progressListener, base + progress / ranked.size()),
              cancelRequested);
      LOGGER.info(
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
      Image fixedImage, Image movingImage, RegistrationParameters params) {
    Image fixedCoarse = null;
    Image movingCoarse = null;
    Image mask = null;
    Image maskCoarse = null;
    Transform centered = null;
    try {
      fixedCoarse = coarse(fixedImage);
      movingCoarse = coarse(movingImage);
      if (params.headMask()) {
        mask = largestBodyMask(fixedImage);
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
          scores.add(
              rotationScore(fixedCoarse, movingCoarse, maskCoarse, centered, rotation, params));
        }
      }
      List<double[]> ranked = new ArrayList<>(candidates);
      ranked.sort(Comparator.comparingDouble(c -> scores.get(candidates.indexOf(c))));
      return ranked.subList(0, Math.min(MULTI_START_RUNS, ranked.size()));
    } finally {
      for (var image : new Image[] {fixedCoarse, movingCoarse, mask, maskCoarse}) {
        if (image != null) {
          image.delete();
        }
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
      Transform centered,
      double[] rotation,
      RegistrationParameters params) {
    VersorRigid3DTransform tx = new VersorRigid3DTransform(centered);
    ImageRegistrationMethod method = new ImageRegistrationMethod();
    try {
      applyRotation(tx, rotation);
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
      tx.delete();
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

      rawCenteredTx =
          SimpleITK.centeredTransformInitializer(
              fixedImage, movingImage, new VersorRigid3DTransform(), initMode);
      rigidTx = new VersorRigid3DTransform(rawCenteredTx);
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
        bodyMask = largestBodyMask(fixedImage);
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

      LOGGER.info(
          "3D rigid registration finished: MI={} | iterations={} | condition={}",
          String.format("%.5f", metricValue),
          totalIterations,
          stopDesc);
      LOGGER.info("Fixed to Moving LPS matrix: {}", java.util.Arrays.toString(fixedToMoving4x4));
      return new Outcome(fixedToMoving4x4, metricValue, totalIterations, stopDesc, Double.NaN);
    } finally {
      // Release the native C++ memory deterministically, before the garbage collector
      if (bodyMask != null) {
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
