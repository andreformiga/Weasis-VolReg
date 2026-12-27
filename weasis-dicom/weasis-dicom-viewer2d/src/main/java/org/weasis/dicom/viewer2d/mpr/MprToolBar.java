/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import javax.swing.JButton;
import javax.swing.JToggleButton;
import org.weasis.core.api.gui.util.ActionW;
import org.weasis.core.api.gui.util.GuiExecutor;
import org.weasis.core.api.util.ResourceUtil;
import org.weasis.core.api.util.ResourceUtil.ActionIcon;
import org.weasis.core.ui.editor.SeriesViewerEvent;
import org.weasis.core.ui.editor.SeriesViewerEvent.EVENT;
import org.weasis.core.ui.editor.SeriesViewerListener;
import org.weasis.core.ui.editor.image.ImageViewerPlugin;
import org.weasis.core.ui.editor.image.ViewCanvas;
import org.weasis.core.ui.util.WtoolBar;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.viewer2d.EventManager;
import org.weasis.dicom.viewer2d.Messages;
import org.weasis.dicom.viewer2d.View2d;

/**
 * Tools that act on the planes of the reconstruction as a whole. On a plain 2D view the free
 * rotation first turns the view into an in-place MPR plane.
 */
public class MprToolBar extends WtoolBar implements SeriesViewerListener {

  private final EventManager eventManager;
  private final JToggleButton freeRotation = new JToggleButton();
  private final JButton backToSeries = new JButton();

  public MprToolBar(EventManager eventManager, int index) {
    super(Messages.getString("MprToolBar.title"), index);
    this.eventManager = eventManager;
    freeRotation.setIcon(ResourceUtil.getToolBarIcon(ActionIcon.ROTATION));
    freeRotation.setToolTipText(Messages.getString("MprToolBar.free.rotation.tip"));
    freeRotation
        .getAccessibleContext()
        .setAccessibleName(Messages.getString("MprToolBar.free.rotation"));
    freeRotation.addActionListener(_ -> applyToSelectedView());
    freeRotation.setEnabled(false);
    add(freeRotation);
    backToSeries.setIcon(ResourceUtil.getToolBarIcon(ActionIcon.RESET));
    backToSeries.setToolTipText(Messages.getString("MprToolBar.back.tip"));
    backToSeries.getAccessibleContext().setAccessibleName(Messages.getString("MprToolBar.back"));
    backToSeries.addActionListener(_ -> backToSeries());
    backToSeries.setEnabled(false);
    add(backToSeries);
    eventManager.addSeriesViewerListener(this);
    eventManager.getMouseActions().addLeftActionListener(this::onLeftAction);
  }

  /** Choosing another tool switches the free rotation off and keeps the tilted plane. */
  public static void stopFreeRotation(ImageViewerPlugin<DicomImageElement> container) {
    if (container == null) {
      return;
    }
    for (ViewCanvas<DicomImageElement> v : container.getImagePanels()) {
      if (v instanceof MprView mprView && mprView.getMprController().isFreeRotation()) {
        mprView.getMprController().setFreeRotation(false);
      }
    }
  }

  private void onLeftAction(String command) {
    GuiExecutor.execute(
        () -> {
          ImageViewerPlugin<DicomImageElement> container =
              eventManager.getSelectedView2dContainer();
          stopFreeRotation(container);
          showCrosshairInLinkedPlanes(container, ActionW.CROSSHAIR.cmd().equals(command));
          refresh();
        });
  }

  /** The planes of a registered pair show the crosshair while its tool is chosen. */
  private static void showCrosshairInLinkedPlanes(
      ImageViewerPlugin<DicomImageElement> container, boolean on) {
    if (container == null) {
      return;
    }
    for (ViewCanvas<DicomImageElement> v : container.getImagePanels()) {
      if (v instanceof MprView mprView && mprView.getMprController().isLinked()) {
        mprView.getMprController().setCrosshairTool(on);
      } else if (!on && v instanceof View2d view2d) {
        view2d.clearCrosshairMark();
      }
    }
  }

  private void applyToSelectedView() {
    ViewCanvas<DicomImageElement> view = eventManager.getSelectedViewPane();
    ImageViewerPlugin<DicomImageElement> container = eventManager.getSelectedView2dContainer();
    boolean on = freeRotation.isSelected();
    if (view instanceof MprView mprView) {
      // Turning the tool off keeps the tilted plane, to scroll, window or measure on it
      mprView.getMprController().setFreeRotation(on);
    } else if (on && container != null && InPlaceMpr.canOpen(view)) {
      InPlaceMpr.open(
          eventManager,
          container,
          view,
          mprView -> {
            mprView.getMprController().setFreeRotation(true);
            refresh();
          });
    } else {
      freeRotation.setSelected(false);
    }
  }

  private void backToSeries() {
    ViewCanvas<DicomImageElement> view = eventManager.getSelectedViewPane();
    ImageViewerPlugin<DicomImageElement> container = eventManager.getSelectedView2dContainer();
    if (view instanceof MprView mprView && isInPlace(mprView, container)) {
      InPlaceMpr.close(eventManager, container, mprView);
    }
  }

  private static boolean isInPlace(MprView view, ImageViewerPlugin<DicomImageElement> container) {
    return view != null && container != null && !(container instanceof MprContainer);
  }

  private void refresh() {
    ViewCanvas<DicomImageElement> view = eventManager.getSelectedViewPane();
    MprView mprView = view instanceof MprView v ? v : null;
    freeRotation.setEnabled(mprView != null || InPlaceMpr.canOpen(view));
    backToSeries.setEnabled(isInPlace(mprView, eventManager.getSelectedView2dContainer()));
    freeRotation.setSelected(mprView != null && mprView.getMprController().isFreeRotation());
  }

  @Override
  public void changingViewContentEvent(SeriesViewerEvent event) {
    EVENT type = event.getEventType();
    if (type == EVENT.SELECT_VIEW || type == EVENT.SELECT || type == EVENT.LAYOUT) {
      refresh();
    }
  }
}
