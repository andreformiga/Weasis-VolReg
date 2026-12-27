/*
 * Copyright (c) 2009-2020 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.fusion;

import java.awt.geom.Point2D;
import java.util.Objects;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.weasis.core.api.gui.util.Filter;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.geometry.GeometryOfSlice;

/**
 * Finds the best-matching PET slice for a given CT/MR slice based on 3D spatial position.
 *
 * <p>Uses the normal-vector dot product to compute the slice location in the PET series' coordinate
 * system, then selects the nearest PET image.
 */
public final class FusionSliceMatcher {

  private FusionSliceMatcher() {}

  /**
   * Finds the PET image that best matches the given CT/MR image's spatial position.
   *
   * @param baseImage the reference CT/MR image
   * @param overlaySeries the PET series to search
   * @param filter optional filter for the PET series
   * @param comparator sort comparator for the PET series
   * @return the best-matching PET image, or null if no match is found
   */
  public static DicomImageElement findMatchingSlice(
      DicomImageElement baseImage,
      MediaSeries<DicomImageElement> overlaySeries,
      Filter<DicomImageElement> filter,
      java.util.Comparator<DicomImageElement> comparator) {
    Objects.requireNonNull(baseImage, "Base image cannot be null");
    Objects.requireNonNull(overlaySeries, "Overlay series cannot be null");

    GeometryOfSlice baseGeometry = baseImage.getSliceGeometry();
    if (baseGeometry == null) {
      return null;
    }

    // Compute the 3D center position of the CT slice
    Vector3d baseCenter = computeSliceCenter(baseGeometry);
    if (baseCenter == null) {
      return null;
    }

    // Find the PET image nearest to this 3D position
    return findNearestOverlaySlice(baseCenter, overlaySeries, filter, comparator);
  }

  /** Finds the acquired target slice nearest the registered center of the source slice. */
  public static DicomImageElement findRegisteredSlice(
      DicomImageElement source,
      MediaSeries<DicomImageElement> sourceSeries,
      MediaSeries<DicomImageElement> targetSeries,
      Filter<DicomImageElement> filter,
      java.util.Comparator<DicomImageElement> comparator) {
    if (isReconstructionPair(sourceSeries, targetSeries)) {
      return findMatchingSlice(source, targetSeries, filter, comparator);
    }
    GeometryOfSlice geometry = source.getSliceGeometry();
    Matrix4d transform = registeredTransform(sourceSeries, targetSeries);
    if (transform == null || geometry == null) {
      return null;
    }
    Vector3d center = computeSliceCenter(geometry);
    if (center == null) {
      return null;
    }
    transform.transformPosition(center);
    return findNearestOverlaySlice(center, targetSeries, filter, comparator);
  }

  /**
   * Maps a patient position of the source series to the registered position in the target series,
   * or returns null when no registration links them. A series reconstructed on the grid of its
   * fixed series shares its frame, so the position is returned as is.
   */
  public static Vector3d mapRegisteredPosition(
      Vector3d position,
      MediaSeries<DicomImageElement> sourceSeries,
      MediaSeries<DicomImageElement> targetSeries) {
    if (isReconstructionPair(sourceSeries, targetSeries)) {
      return new Vector3d(position);
    }
    Matrix4d transform = registeredTransform(sourceSeries, targetSeries);
    return transform == null ? null : transform.transformPosition(new Vector3d(position));
  }

  private static boolean isReconstructionPair(
      MediaSeries<DicomImageElement> sourceSeries, MediaSeries<DicomImageElement> targetSeries) {
    return (sourceSeries instanceof RegisteredResliceSeries sourceReslice
            && sourceReslice.fixed() == targetSeries)
        || (targetSeries instanceof RegisteredResliceSeries targetReslice
            && targetReslice.fixed() == sourceSeries);
  }

  /** Source-to-target transform (LPS), from the matrix stored for either order of the pair. */
  private static Matrix4d registeredTransform(
      MediaSeries<DicomImageElement> sourceSeries, MediaSeries<DicomImageElement> targetSeries) {
    double[] matrix = FusionController.getRegisteredTransform(sourceSeries, targetSeries);
    boolean reverse = matrix == null;
    if (reverse) {
      matrix = FusionController.getRegisteredTransform(targetSeries, sourceSeries);
    }
    if (matrix == null) {
      var byFrames = FusionController.getTransformBetweenFrames(sourceSeries, targetSeries);
      if (byFrames == null) {
        return null;
      }
      matrix = byFrames.matrix();
      reverse = byFrames.reverse();
    }
    // Registration stores row-major LPS matrices, while JOML reads column-major arrays.
    Matrix4d transform = new Matrix4d().set(matrix).transpose();
    return reverse ? transform.invert() : transform;
  }

  private static Vector3d computeSliceCenter(GeometryOfSlice geometry) {
    Vector3d dimensions = geometry.getDimensions();
    if (geometry.getTLHC() == null
        || geometry.getRow() == null
        || geometry.getColumn() == null
        || geometry.getVoxelSpacing() == null
        || dimensions == null) {
      return null;
    }
    // Center pixel position (half of rows and columns)
    return geometry.getPosition(new Point2D.Double(dimensions.y * 0.5, dimensions.x * 0.5));
  }

  private static DicomImageElement findNearestOverlaySlice(
      Vector3d position3D,
      MediaSeries<DicomImageElement> overlaySeries,
      Filter<DicomImageElement> filter,
      java.util.Comparator<DicomImageElement> comparator) {

    // Get a reference PET image to determine the normal vector
    DicomImageElement refOverlayImage = overlaySeries.getMedia(0, filter, comparator);
    if (refOverlayImage == null) {
      return null;
    }

    GeometryOfSlice overlayGeometry = refOverlayImage.getSliceGeometry();
    if (overlayGeometry == null) {
      return null;
    }

    Vector3d normal = overlayGeometry.getNormal();
    if (normal == null) {
      return null;
    }

    // Project the 3D position onto the PET series' normal axis
    double location = position3D.x * normal.x + position3D.y * normal.y + position3D.z * normal.z;

    return overlaySeries.getNearestImage(location, 0, filter, comparator);
  }
}
