/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.weasis.dicom.viewer2d.mpr.MprContainer;
import org.weasis.dicom.viewer2d.mpr.MprView;

class DicomSynchManagerMprPlaneTest {

  @Test
  void aPlaneOfTheMprContainerKeepsItsPosition() {
    assertTrue(DicomSynchManager.isMprPlane(mock(MprContainer.class), mock(MprView.class)));
  }

  @Test
  void aPlaneReconstructedInTheViewOfASeriesKeepsItsPosition() {
    assertTrue(DicomSynchManager.isMprPlane(mock(View2dContainer.class), mock(MprView.class)));
  }

  @Test
  void aPlainSeriesViewStillRefreshesFromTheSlider() {
    assertFalse(DicomSynchManager.isMprPlane(mock(View2dContainer.class), mock(View2d.class)));
  }
}
