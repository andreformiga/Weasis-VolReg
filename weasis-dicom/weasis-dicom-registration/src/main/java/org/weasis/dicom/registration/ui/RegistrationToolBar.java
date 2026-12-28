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

import org.weasis.core.api.util.Bundles;
import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.JToggleButton;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.api.util.ResourceUtil;
import org.weasis.core.ui.editor.image.ViewCanvas;
import org.weasis.core.ui.util.WtoolBar;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.DicomSeries;
import org.weasis.dicom.registration.Messages;
import org.weasis.dicom.viewer2d.fusion.FusionCompatibility;
import org.weasis.dicom.viewer2d.fusion.FusionController;

/**
 * Toolbar button that registers two series: the first view clicked gives the fixed series, the
 * second one the series registered onto it.
 */
public class RegistrationToolBar extends WtoolBar {

  private static final String REGISTRATION_ICON = "svg/action/registration.svg"; // NON-NLS

  private final JToggleButton pickButton =
      new JToggleButton(
          ResourceUtil.getIcon(REGISTRATION_ICON)
              .derive(ResourceUtil.TOOLBAR_ICON_SIZE, ResourceUtil.TOOLBAR_ICON_SIZE));
  private final AWTEventListener clickListener = this::onAwtEvent;

  private final Consumer<String> status;
  private final BiConsumer<DicomSeries, List<DicomSeries>> registrar;

  private final Map<Component, Cursor> savedCursors = new WeakHashMap<>();

  private DicomSeries fixed;
  private final List<DicomSeries> movings = new ArrayList<>();
  private Runnable onPickStart = () -> {};
  private Cursor pickCursor;

  public RegistrationToolBar(
      int index, Consumer<String> status, BiConsumer<DicomSeries, List<DicomSeries>> registrar) {
    super(Messages.getString("tool.title"), index);
    this.status = status;
    this.registrar = registrar;
    pickButton.setToolTipText(Messages.getString("pick.tooltip"));
    pickButton.addActionListener(
        e -> {
          boolean picking = pickButton.isSelected();
          setPicking(picking);
          if (picking) {
            onPickStart.run();
          }
          report(Messages.getString(picking ? "pick.fixed" : "pick.canceled"));
        });
    add(pickButton);
  }

  /** Runs when the button is switched on, to let other tools stand down. */
  public void setOnPickStart(Runnable onPickStart) {
    this.onPickStart = onPickStart;
  }

  private void setPicking(boolean picking) {
    fixed = null;
    movings.clear();
    pickButton.setSelected(picking);
    Toolkit toolkit = Toolkit.getDefaultToolkit();
    toolkit.removeAWTEventListener(clickListener);
    restoreCursors();
    if (picking) {
      pickCursor = RegistrationCursor.create(RegistrationCursor.FIXED_STEP);
      toolkit.addAWTEventListener(
          clickListener, AWTEvent.MOUSE_EVENT_MASK | AWTEvent.KEY_EVENT_MASK);
    }
  }

  /** Shows the pick cursor on the view under the mouse, remembering the cursor it replaces. */
  private void showPickCursor(Component view) {
    if (pickCursor == null || view == null || view.getCursor() == pickCursor) {
      return;
    }
    savedCursors.putIfAbsent(view, view.isCursorSet() ? view.getCursor() : null);
    view.setCursor(pickCursor);
  }

  private void restoreCursors() {
    savedCursors.forEach(Component::setCursor);
    savedCursors.clear();
    pickCursor = null;
  }

  private void onAwtEvent(AWTEvent event) {
    if (event.getID() == KeyEvent.KEY_RELEASED
        && event instanceof KeyEvent key
        && key.getKeyCode() == KeyEvent.VK_SHIFT) {
      finishPicking();
      return;
    }
    if ((event.getID() == MouseEvent.MOUSE_MOVED || event.getID() == MouseEvent.MOUSE_ENTERED)
        && event instanceof MouseEvent move) {
      showPickCursor(viewOf(move.getComponent()));
      return;
    }
    if (event.getID() != MouseEvent.MOUSE_PRESSED
        || !(event instanceof MouseEvent mouse)
        || mouse.getButton() != MouseEvent.BUTTON1
        || !(viewOf(mouse.getComponent()) instanceof ViewCanvas<?> canvas)) {
      return;
    }
    @SuppressWarnings("unchecked")
    var view = (ViewCanvas<DicomImageElement>) canvas;
    MediaSeries<DicomImageElement> source = FusionController.resolveSourceSeries(view);
    if (source instanceof DicomSeries series) {
      pick(series, mouse.isShiftDown());
    }
  }

  /**
   * Takes the series of a clicked view as the fixed one, then as one to register. With Shift held,
   * more series can be added; the registration starts when Shift is released.
   */
  void pick(DicomSeries series, boolean shift) {
    if (!pickButton.isSelected()) {
      return;
    }
    if (fixed == null) {
      pickFixed(series);
    } else {
      pickMoving(series, shift);
    }
  }

  private void pickFixed(DicomSeries series) {
    fixed = series;
    Cursor movingCursor = RegistrationCursor.create(RegistrationCursor.MOVING_STEP);
    if (movingCursor != null) {
      pickCursor = movingCursor;
      savedCursors.keySet().forEach(c -> c.setCursor(movingCursor));
    }
    report(Messages.getString("pick.moving"));
  }

  private void pickMoving(DicomSeries series, boolean shift) {
    if (series == fixed || movings.contains(series)) {
      report(Messages.getString("pick.same"));
      return;
    }
    if (!FusionCompatibility.isRegistrationCandidate(fixed, series)) {
      report(Messages.getString("pick.invalid"));
      return;
    }
    movings.add(series);
    if (shift) {
      report(Bundles.format(Messages.getString("pick.more"), movings.size()));
    } else {
      finishPicking();
    }
  }

  private void finishPicking() {
    if (fixed == null || movings.isEmpty()) {
      return;
    }
    DicomSeries fixedSeries = fixed;
    List<DicomSeries> selected = List.copyOf(movings);
    setPicking(false);
    registrar.accept(fixedSeries, selected);
  }

  private static Component viewOf(Component component) {
    Component c = component;
    while (c != null && !(c instanceof ViewCanvas<?>)) {
      c = c.getParent();
    }
    return c;
  }

  private void report(String text) {
    status.accept(text);
  }
}
