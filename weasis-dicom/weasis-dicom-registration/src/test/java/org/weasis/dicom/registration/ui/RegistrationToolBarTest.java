/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.JToggleButton;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.registration.Messages;
import org.weasis.dicom.viewer2d.fusion.FusionCompatibility;

class RegistrationToolBarTest {

  private final List<String> messages = new ArrayList<>();
  private final List<List<DicomSeries>> registered = new ArrayList<>();
  private final RegistrationToolBar toolBar =
      new RegistrationToolBar(
          1,
          messages::add,
          (fixed, movings) -> {
            registered.add(List.of(fixed));
            registered.add(movings);
          });

  private JToggleButton button() {
    return Arrays.stream(toolBar.getComponents())
        .filter(JToggleButton.class::isInstance)
        .map(JToggleButton.class::cast)
        .findFirst()
        .orElseThrow();
  }

  @Test
  void first_series_is_fixed_and_second_is_moving() {
    DicomSeries a = mock(DicomSeries.class);
    DicomSeries b = mock(DicomSeries.class);
    try (MockedStatic<FusionCompatibility> compat = mockStatic(FusionCompatibility.class)) {
      compat.when(() -> FusionCompatibility.isRegistrationCandidate(any(), any())).thenReturn(true);
      button().doClick();
      toolBar.pick(a, false);
      assertTrue(registered.isEmpty());
      assertEquals(Messages.getString("pick.moving"), messages.getLast());
      toolBar.pick(b, false);
    }
    assertEquals(List.of(List.of(a), List.of(b)), registered);
    assertFalse(button().isSelected());
  }

  @Test
  void same_series_twice_is_refused() {
    DicomSeries a = mock(DicomSeries.class);
    button().doClick();
    toolBar.pick(a, false);
    toolBar.pick(a, false);
    assertTrue(registered.isEmpty());
    assertEquals(Messages.getString("pick.same"), messages.getLast());
    assertTrue(button().isSelected());
  }

  @Test
  void pressing_the_button_again_cancels_the_selection() {
    DicomSeries a = mock(DicomSeries.class);
    button().doClick();
    toolBar.pick(a, false);
    button().doClick();
    toolBar.pick(a, false);
    assertTrue(registered.isEmpty());
    assertEquals(Messages.getString("pick.canceled"), messages.getLast());
  }

  @Test
  void shift_collects_several_moving_series_until_it_is_released() {
    DicomSeries a = mock(DicomSeries.class);
    DicomSeries b = mock(DicomSeries.class);
    DicomSeries c = mock(DicomSeries.class);
    DicomSeries d = mock(DicomSeries.class);
    try (MockedStatic<FusionCompatibility> compat = mockStatic(FusionCompatibility.class)) {
      compat.when(() -> FusionCompatibility.isRegistrationCandidate(any(), any())).thenReturn(true);
      button().doClick();
      toolBar.pick(a, false);
      toolBar.pick(b, true);
      toolBar.pick(b, true);
      assertEquals(Messages.getString("pick.same"), messages.getLast());
      toolBar.pick(c, true);
      assertTrue(registered.isEmpty());
      assertTrue(button().isSelected());
      toolBar.pick(d, false);
    }
    assertEquals(List.of(List.of(a), List.of(b, c, d)), registered);
    assertFalse(button().isSelected());
  }
}
