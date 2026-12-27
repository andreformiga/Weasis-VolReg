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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RegisteredTransformsTest {

  private static final double[] M = {1, 0, 0, 5, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

  @Test
  void stores_a_copy_and_returns_a_copy() {
    RegisteredTransforms store = new RegisteredTransforms();
    double[] input = M.clone();
    store.put("a", "b", input);
    input[3] = 99;
    double[] out = store.get("a", "b");
    assertArrayEquals(M, out);
    out[3] = 77;
    assertArrayEquals(M, store.get("a", "b"));
    assertNull(store.get("b", "a"));
  }

  @Test
  void removing_a_series_drops_every_pair_that_uses_it() {
    RegisteredTransforms store = new RegisteredTransforms();
    store.put("a", "b", M);
    store.put("c", "a", M);
    store.put("c", "d", M);
    store.removeSeries("a");
    assertNull(store.get("a", "b"));
    assertNull(store.get("c", "a"));
    assertNotNull(store.get("c", "d"));
  }

  @Test
  void keeps_only_the_most_recent_entries() {
    RegisteredTransforms store = new RegisteredTransforms();
    for (int i = 0; i < RegisteredTransforms.MAX_ENTRIES + 5; i++) {
      store.put("f" + i, "m", M);
    }
    assertNull(store.get("f0", "m"));
    assertNotNull(store.get("f" + (RegisteredTransforms.MAX_ENTRIES + 4), "m"));
  }

  @Test
  void finds_the_pair_matrix_from_the_frames_of_reference_in_both_orders() {
    RegisteredTransforms store = new RegisteredTransforms();
    store.put("a", "b", "frameA", "frameB", M);
    var forward = store.getByFrames("frameA", "frameB");
    assertArrayEquals(M, forward.matrix());
    assertFalse(forward.reverse());
    var backward = store.getByFrames("frameB", "frameA");
    assertArrayEquals(M, backward.matrix());
    assertTrue(backward.reverse());
    assertNull(store.getByFrames("frameA", "frameC"));
    assertNull(store.getByFrames("frameA", "frameA"));
    assertNull(store.getByFrames(null, "frameB"));
  }

  @Test
  void a_pair_stored_without_frames_is_not_found_by_frames() {
    RegisteredTransforms store = new RegisteredTransforms();
    store.put("a", "b", M);
    assertNull(store.getByFrames("frameA", "frameB"));
  }
}
