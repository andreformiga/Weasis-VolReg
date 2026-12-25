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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.ui.editor.image.ViewCanvas;
import org.weasis.dicom.codec.DicomImageElement;

class FusionViewsShowingTest {

  @SuppressWarnings("unchecked")
  private static ViewCanvas<DicomImageElement> view(MediaSeries<DicomImageElement> series) {
    ViewCanvas<DicomImageElement> view = mock(ViewCanvas.class);
    when(view.getSeries()).thenReturn(series);
    return view;
  }

  @SuppressWarnings("unchecked")
  @Test
  void findsTheViewOfTheFixedSeriesWhateverThePaneOrder() {
    MediaSeries<DicomImageElement> fixed = mock(MediaSeries.class);
    MediaSeries<DicomImageElement> other = mock(MediaSeries.class);
    var otherView = view(other);
    var fixedView = view(fixed);
    assertEquals(
        List.of(fixedView), FusionController.viewsShowing(List.of(otherView, fixedView), fixed));
    assertTrue(FusionController.viewsShowing(List.of(otherView), fixed).isEmpty());
  }
}
