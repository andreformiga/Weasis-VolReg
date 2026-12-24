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

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.Toolkit;
import java.awt.event.AWTEventListener;
import java.awt.event.MouseEvent;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import javax.swing.JToggleButton;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.api.util.ResourceUtil;
import org.weasis.core.api.util.ResourceUtil.ActionIcon;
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

  private final JToggleButton pickButton =
      new JToggleButton(ResourceUtil.getToolBarIcon(ActionIcon.SYNCH));
  private final AWTEventListener clickListener = this::onAwtEvent;

  private final Consumer<String> status;
  private final BiConsumer<DicomSeries, DicomSeries> registrar;

  private DicomSeries fixed;
  private Runnable onPickStart = () -> {};

  public RegistrationToolBar(
      int index, Consumer<String> status, BiConsumer<DicomSeries, DicomSeries> registrar) {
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
    pickButton.setSelected(picking);
    Toolkit toolkit = Toolkit.getDefaultToolkit();
    toolkit.removeAWTEventListener(clickListener);
    if (picking) {
      toolkit.addAWTEventListener(clickListener, AWTEvent.MOUSE_EVENT_MASK);
    }
  }

  private void onAwtEvent(AWTEvent event) {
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
      pick(series);
    }
  }

  /** Takes the series of a clicked view as the fixed one, then as the one to register. */
  void pick(DicomSeries series) {
    if (!pickButton.isSelected()) {
      return;
    }
    if (fixed == null) {
      pickFixed(series);
    } else {
      pickMoving(series);
    }
  }

  private void pickFixed(DicomSeries series) {
    fixed = series;
    report(Messages.getString("pick.moving"));
  }

  private void pickMoving(DicomSeries series) {
    if (series == fixed) {
      report(Messages.getString("pick.same"));
      return;
    }
    if (!FusionCompatibility.isRegistrationCandidate(fixed, series)) {
      report(Messages.getString("pick.invalid"));
      return;
    }
    DicomSeries fixedSeries = fixed;
    setPicking(false);
    registrar.accept(fixedSeries, series);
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
