/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.core.ui.editor.image;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.Answers.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.osgi.service.prefs.Preferences;
import org.weasis.core.api.gui.util.ActionW;
import org.weasis.core.api.gui.util.GuiUtils;
import org.weasis.core.api.service.UICore;
import org.weasis.core.api.service.WProperties;

class MouseActionsTest {

  private static Preferences saved(Map<String, String> values, int version) {
    Preferences root = mock(Preferences.class);
    Preferences node = mock(Preferences.class);
    when(root.node(MouseActions.PREFERENCE_NODE)).thenReturn(node);
    when(node.getInt(MouseActions.P_DEFAULTS_VERSION, 0)).thenReturn(version);
    values.forEach((k, v) -> when(node.get(k, null)).thenReturn(v));
    values.forEach(
        (k, v) ->
            when(node.get(
                    org.mockito.ArgumentMatchers.eq(k), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(v));
    return root;
  }

  private static MouseActions create(Preferences prefs) {
    try (MockedStatic<GuiUtils> gui = mockStatic(GuiUtils.class, CALLS_REAL_METHODS)) {
      UICore core = mock(UICore.class, RETURNS_DEEP_STUBS);
      when(core.getSystemPreferences()).thenReturn(new WProperties());
      gui.when(GuiUtils::getUICore).thenReturn(core);
      return new MouseActions(prefs);
    }
  }

  private static Map<String, String> buttons(String left, String middle, String right) {
    Map<String, String> m = new HashMap<>();
    m.put(MouseActions.P_MOUSE_LEFT, left);
    m.put(MouseActions.P_MOUSE_MIDDLE, middle);
    m.put(MouseActions.P_MOUSE_RIGHT, right);
    m.put(MouseActions.P_MOUSE_WHEEL, ActionW.SCROLL_SERIES.cmd());
    return m;
  }

  private static void assertDefaults(MouseActions a) {
    assertAll(
        () -> assertEquals(ActionW.ZOOM.cmd(), a.getLeft()),
        () -> assertEquals(ActionW.WINLEVEL.cmd(), a.getMiddle()),
        () -> assertEquals(ActionW.SCROLL_SERIES.cmd(), a.getRight()));
  }

  @Test
  void newDefaults() {
    assertDefaults(create(null));
  }

  @Test
  void formerDefaultsSavedByAnOldVersionMoveToTheNewOnes() {
    assertDefaults(
        create(
            saved(
                buttons(ActionW.WINLEVEL.cmd(), ActionW.PAN.cmd(), ActionW.CONTEXTMENU.cmd()), 0)));
  }

  @Test
  void aChoiceOfTheUserIsKept() {
    MouseActions a =
        create(saved(buttons(ActionW.PAN.cmd(), ActionW.PAN.cmd(), ActionW.CONTEXTMENU.cmd()), 0));
    assertEquals(ActionW.PAN.cmd(), a.getLeft());
  }

  @Test
  void formerDefaultsChosenAfterTheMigrationAreKept() {
    MouseActions a =
        create(
            saved(
                buttons(ActionW.WINLEVEL.cmd(), ActionW.PAN.cmd(), ActionW.CONTEXTMENU.cmd()),
                MouseActions.DEFAULTS_VERSION));
    assertEquals(ActionW.WINLEVEL.cmd(), a.getLeft());
  }
}
