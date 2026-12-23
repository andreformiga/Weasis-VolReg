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

  private final Map<Key, double[]> matrices =
      new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, double[]> eldest) {
          return size() > MAX_ENTRIES;
        }
      };

  private record Key(String fixedUid, String movingUid) {}

  synchronized void put(String fixedUid, String movingUid, double[] matrix) {
    matrices.put(new Key(fixedUid, movingUid), matrix.clone());
  }

  synchronized double[] get(String fixedUid, String movingUid) {
    double[] m = matrices.get(new Key(fixedUid, movingUid));
    return m == null ? null : m.clone();
  }

  /** Drops the matrices of every pair that involves the series. */
  synchronized void removeSeries(String seriesUid) {
    matrices
        .keySet()
        .removeIf(k -> k.fixedUid().equals(seriesUid) || k.movingUid().equals(seriesUid));
  }
}
