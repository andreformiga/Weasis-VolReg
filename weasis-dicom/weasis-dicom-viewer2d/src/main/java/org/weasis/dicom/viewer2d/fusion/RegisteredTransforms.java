/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.fusion;

import java.util.LinkedHashMap;
import java.util.Map;

/** Bounded store of the registration matrices, keyed by the (fixed, moving) series UID pair. */
final class RegisteredTransforms {

  static final int MAX_ENTRIES = 32;

  private final Map<Key, Stored> matrices =
      new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Stored> eldest) {
          return size() > MAX_ENTRIES;
        }
      };

  private record Key(String fixedUid, String movingUid) {}

  private record Stored(double[] matrix, String fixedFrame, String movingFrame) {}

  /** A matrix found through frames of reference; {@code reverse} means it maps target to source. */
  record FrameMatch(double[] matrix, boolean reverse) {}

  synchronized void put(String fixedUid, String movingUid, double[] matrix) {
    put(fixedUid, movingUid, null, null, matrix);
  }

  /** Also records the frames of reference of the pair, so other series of both exams can use it. */
  synchronized void put(
      String fixedUid, String movingUid, String fixedFrame, String movingFrame, double[] matrix) {
    matrices.put(new Key(fixedUid, movingUid), new Stored(matrix.clone(), fixedFrame, movingFrame));
  }

  synchronized double[] get(String fixedUid, String movingUid) {
    Stored e = matrices.get(new Key(fixedUid, movingUid));
    return e == null ? null : e.matrix().clone();
  }

  /**
   * The matrix of a registered pair whose fixed and moving series lie in the given frames of
   * reference, in either order, or null. Series of one frame share its coordinates, so the matrix
   * of the pair holds for all of them.
   */
  synchronized FrameMatch getByFrames(String sourceFrame, String targetFrame) {
    if (sourceFrame == null || targetFrame == null || sourceFrame.equals(targetFrame)) {
      return null;
    }
    FrameMatch reversed = null;
    for (Stored e : matrices.values()) {
      if (sourceFrame.equals(e.fixedFrame()) && targetFrame.equals(e.movingFrame())) {
        return new FrameMatch(e.matrix().clone(), false);
      }
      if (reversed == null
          && sourceFrame.equals(e.movingFrame())
          && targetFrame.equals(e.fixedFrame())) {
        reversed = new FrameMatch(e.matrix().clone(), true);
      }
    }
    return reversed;
  }

  /** Drops the matrices of every pair that involves the series. */
  synchronized void removeSeries(String seriesUid) {
    matrices
        .keySet()
        .removeIf(k -> k.fixedUid().equals(seriesUid) || k.movingUid().equals(seriesUid));
  }
}
