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

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.itk.simple.AffineTransform;
import org.itk.simple.Image;
import org.itk.simple.ImageRegistrationMethod;
import org.itk.simple.InterpolatorEnum;
import org.itk.simple.LabelShapeStatisticsImageFilter;
import org.itk.simple.PhysicalPointImageSource;
import org.itk.simple.PixelIDValueEnum;
import org.itk.simple.SimpleITK;
import org.itk.simple.Transform;
import org.itk.simple.TranslationTransform;
import org.itk.simple.VectorDouble;
import org.itk.simple.VectorUInt32;

/**
 * Diagnostic only: where the skull of the registered series is still offset from the fixed one. The
 * bone band is split in eight sectors around a center (left or right, posterior or anterior,
 * inferior or superior in LPS) and each sector gets its own translation-only fit. The offsets say
 * whether the residual is global, local (a displaced bone flap) or grows with the distance (a scale
 * or shape difference that no rigid transform removes).
 */
final class ResidualMap {

  /** Sectors with fewer bone voxels than this (at the reduced resolution) are skipped. */
  static final long MIN_SECTOR_VOXELS = 2000;

  private static final long REDUCTION = 2;
  private static final double SAMPLING = 0.3;
  private static final double SIGMA_MM = 0.8;
  private static final String[] SIDE = {"right", "left"};
  private static final String[] DEPTH = {"anterior", "posterior"};
  private static final String[] HEIGHT = {"inferior", "superior"};

  /** Offset of the registered series from the fixed one in one sector, in LPS mm. */
  record Sector(String name, long voxels, double[] center, double[] offset) {}

  record Result(List<Sector> sectors, ResidualFit.Result fit) {}

  private ResidualMap() {}

  /**
   * @param fixedBone fixed image clamped to the bone range
   * @param movingBone moving image clamped to the same range
   * @param boneMask band around the fixed bone, on the grid of {@code fixedBone}
   * @param center LPS point that splits the sectors
   * @param fixedToMoving4x4 final pose, row-major
   * @return null if fewer than four sectors had enough bone
   */
  static Result measure(
      Image fixedBone,
      Image movingBone,
      Image boneMask,
      double[] center,
      double[] fixedToMoving4x4,
      BooleanSupplier cancelRequested) {
    Image fixed = null;
    Image mask = null;
    Image moved = null;
    Image points = null;
    Image[] axes = new Image[3];
    AffineTransform pose = null;
    PhysicalPointImageSource source = new PhysicalPointImageSource();
    try {
      fixed = reduced(fixedBone, InterpolatorEnum.sitkLinear);
      mask = reduced(boneMask, InterpolatorEnum.sitkNearestNeighbor);
      pose = poseOf(fixedToMoving4x4);
      moved = SimpleITK.resample(movingBone, fixed, pose, InterpolatorEnum.sitkLinear, 0.0);
      source.setReferenceImage(fixed);
      points = source.execute();
      for (int k = 0; k < 3; k++) {
        axes[k] = SimpleITK.vectorIndexSelectionCast(points, k, PixelIDValueEnum.sitkFloat32);
      }
      List<Sector> sectors = new ArrayList<>();
      for (int code = 0; code < 8; code++) {
        if (cancelRequested != null && cancelRequested.getAsBoolean()) {
          return null;
        }
        Sector sector = measureSector(fixed, moved, mask, axes, center, code);
        if (sector != null) {
          sectors.add(sector);
        }
      }
      if (sectors.size() < 4) {
        return null;
      }
      double[][] centers = sectors.stream().map(Sector::center).toArray(double[][]::new);
      double[][] offsets = sectors.stream().map(Sector::offset).toArray(double[][]::new);
      return new Result(sectors, ResidualFit.fit(centers, offsets));
    } finally {
      source.delete();
      for (var item : new Image[] {fixed, mask, moved, points, axes[0], axes[1], axes[2]}) {
        if (item != null) {
          item.delete();
        }
      }
      if (pose != null) {
        pose.delete();
      }
    }
  }

  /**
   * Same physical points as every second voxel of the image. {@code SimpleITK.shrink} is not used:
   * with an even factor it labels the reduced grid half a voxel away from the samples it keeps.
   */
  private static Image reduced(Image image, InterpolatorEnum interpolator) {
    VectorUInt32 size = new VectorUInt32();
    VectorDouble spacing = new VectorDouble();
    for (int k = 0; k < 3; k++) {
      size.add((image.getSize().get(k) + REDUCTION - 1) / REDUCTION);
      spacing.add(image.getSpacing().get(k) * REDUCTION);
    }
    TranslationTransform identity = new TranslationTransform(3);
    try {
      return SimpleITK.resample(
          image,
          size,
          identity,
          interpolator,
          image.getOrigin(),
          spacing,
          image.getDirection(),
          0.0,
          image.getPixelID());
    } finally {
      identity.delete();
    }
  }

  private static Sector measureSector(
      Image fixed, Image moved, Image mask, Image[] axes, double[] center, int code) {
    Image sectorMask = null;
    LabelShapeStatisticsImageFilter shape = new LabelShapeStatisticsImageFilter();
    try {
      sectorMask = sectorMask(mask, axes, center, code);
      shape.execute(sectorMask);
      if (shape.getLabels().size() == 0
          || shape.getNumberOfPixels(1).compareTo(BigInteger.valueOf(MIN_SECTOR_VOXELS)) < 0) {
        return null;
      }
      VectorDouble c = shape.getCentroid(1);
      double[] offset = fitTranslation(fixed, moved, sectorMask);
      String name = SIDE[code & 1] + " " + DEPTH[(code >> 1) & 1] + " " + HEIGHT[(code >> 2) & 1];
      return new Sector(
          name,
          shape.getNumberOfPixels(1).longValue(),
          new double[] {c.get(0), c.get(1), c.get(2)},
          offset);
    } finally {
      shape.delete();
      if (sectorMask != null) {
        sectorMask.delete();
      }
    }
  }

  /** Bit 0: left (+x), bit 1: posterior (+y), bit 2: superior (+z), around {@code center}. */
  private static Image sectorMask(Image mask, Image[] axes, double[] center, int code) {
    Image result = mask;
    boolean own = false;
    for (int k = 0; k < 3; k++) {
      boolean positive = ((code >> k) & 1) == 1;
      Image side =
          positive ? SimpleITK.greater(axes[k], center[k]) : SimpleITK.less(axes[k], center[k]);
      Image next = SimpleITK.and(result, side);
      side.delete();
      if (own) {
        result.delete();
      }
      result = next;
      own = true;
    }
    return result;
  }

  /** Translation that matches the registered series to the fixed one inside the mask. */
  private static double[] fitTranslation(Image fixed, Image moved, Image sectorMask) {
    ImageRegistrationMethod registration = new ImageRegistrationMethod();
    TranslationTransform translation = new TranslationTransform(3);
    try {
      registration.setMetricAsMeanSquares();
      registration.setMetricFixedMask(sectorMask);
      registration.setMetricSamplingStrategy(
          ImageRegistrationMethod.MetricSamplingStrategyType.RANDOM);
      registration.setMetricSamplingPercentage(SAMPLING, 1);
      registration.setInterpolator(InterpolatorEnum.sitkLinear);
      registration.setOptimizerAsRegularStepGradientDescent(
          1.0,
          1.0e-3,
          100,
          0.5,
          1.0e-6,
          ImageRegistrationMethod.EstimateLearningRateType.EachIteration);
      registration.setOptimizerScalesFromPhysicalShift();
      registration.setShrinkFactorsPerLevel(new VectorUInt32(new long[] {1}));
      registration.setSmoothingSigmasPerLevel(new VectorDouble(new double[] {SIGMA_MM}));
      registration.smoothingSigmasAreSpecifiedInPhysicalUnitsOn();
      registration.setInitialTransform(translation, true);
      Transform ignored = registration.execute(fixed, moved);
      ignored.delete();
      VectorDouble t = translation.getOffset();
      return new double[] {t.get(0), t.get(1), t.get(2)};
    } finally {
      registration.delete();
      translation.delete();
    }
  }

  private static AffineTransform poseOf(double[] m) {
    AffineTransform tx = new AffineTransform(3);
    tx.setMatrix(
        new VectorDouble(new double[] {m[0], m[1], m[2], m[4], m[5], m[6], m[8], m[9], m[10]}));
    tx.setTranslation(new VectorDouble(new double[] {m[3], m[7], m[11]}));
    return tx;
  }
}
