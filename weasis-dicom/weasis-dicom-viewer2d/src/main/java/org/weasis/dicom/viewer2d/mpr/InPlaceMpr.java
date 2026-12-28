/*
 * Copyright (c) 2024 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.mpr;

import java.util.Objects;
import java.util.function.Consumer;
import javax.swing.SwingUtilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.weasis.core.api.gui.util.ActionW;
import org.weasis.core.api.gui.util.GuiExecutor;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.ui.editor.image.DefaultView2d;
import org.weasis.core.ui.editor.image.ImageViewerPlugin;
import org.weasis.core.ui.editor.image.ViewCanvas;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.explorer.LoadLocalDicom;
import org.weasis.dicom.viewer2d.EventManager;
import org.weasis.dicom.viewer2d.View2d;
import org.weasis.dicom.viewer2d.mpr.MprView.Plane;

/**
 * Reconstructs a series as a single MPR plane in the cell of the viewer where it is shown, instead
 * of opening the three-plane MPR viewer. The plane is the acquisition plane of the series.
 */
public final class InPlaceMpr {
  private static final Logger LOGGER = LoggerFactory.getLogger(InPlaceMpr.class);

  private InPlaceMpr() {}

  public static boolean canOpen(ViewCanvas<DicomImageElement> view) {
    return view instanceof View2d
        && view.getSeries() != null
        && view.getSeries().size(null) >= DefaultView2d.MINIMAL_IMAGES_FOR_3D;
  }

  /**
   * Replaces the view by an MPR view of its series and builds the volume in the background.
   *
   * @param onReady called on the EDT once the plane is shown
   */
  public static MprView open(
      EventManager eventManager,
      ImageViewerPlugin<DicomImageElement> container,
      ViewCanvas<DicomImageElement> view,
      Consumer<MprView> onReady) {
    if (!canOpen(view)) {
      return null;
    }
    MediaSeries<DicomImageElement> series =
        LoadLocalDicom.confirmSplittingMultiPhaseSeries(view.getSeries());
    DicomImageElement image = series == null ? null : series.getMedia(0, null, null);
    if (image == null) {
      return null;
    }

    MprController controller = new MprController();
    MprView mprView = new MprView(eventManager, controller);
    Plane plane = Plane.getAcquisitionPlane(image);
    mprView.registerDefaultListeners();
    mprView.setType(plane);
    controller.getAxesControl().addPropertyChangeListener(mprView);
    mprView.showCrossLines(false, false);

    container.setSelectedAndGetFocus();
    if (!container.replaceView(view, mprView)) {
      mprView.disposeView();
      return null;
    }
    mprView.setSeries(series);

    MprHost host =
        new MprHost() {
          @Override
          public MprController getMprController() {
            return controller;
          }

          @Override
          public MprView getMprView(Plane p) {
            return p == plane ? mprView : null;
          }
        };
    Thread build =
        new Thread(
            () -> {
              try {
                MPRGenerator.createMissingSeries(host, mprView);
                controller.useSeriesScrollStep();
                GuiExecutor.execute(
                    () -> {
                      if (eventManager.getSelectedViewPane() == mprView) {
                        eventManager
                            .getAction(ActionW.SCROLL_SERIES)
                            .ifPresent(a -> a.setScrollScale(controller.getScrollStep()));
                      }
                      onReady.accept(mprView);
                    });
              } catch (Exception e) {
                LOGGER.error("Build the in-place MPR", e);
              }
            },
            "In-place MPR"); // NON-NLS
    build.setDaemon(true);
    build.start();
    SwingUtilities.invokeLater(() -> container.setSelectedImagePaneFromFocus(mprView));
    return mprView;
  }

  /**
   * Shows another plane of the volume in the view, at the same anatomical point, and does the same
   * in the view of the registered series linked to it, so that the pair stays on one plane.
   */
  public static void changePlane(MprView view, Plane plane) {
    MprController controller = view.getMprController();
    if (plane == null || plane == view.getPlane() || controller.getVolume() == null) {
      return;
    }
    MprController other = controller.getLinkedController();
    switchPlane(view, plane);
    if (other != null) {
      other.getMprViews().forEach(v -> switchPlane(v, plane));
    }
    EventManager eventManager = EventManager.getInstance();
    if (eventManager.getSelectedViewPane() == view) {
      eventManager.updateComponentsListener(view);
    }
  }

  private static void switchPlane(MprView view, Plane plane) {
    MprController controller = view.getMprController();
    controller.getMprAxis(view.getPlane()).setMprView(null);
    view.changePlane(plane);
    ObliqueMpr.showPlane(controller, view, plane);
  }

  /** Puts the plain 2D view of the series back in place of the MPR view. */
  public static View2d close(
      EventManager eventManager, ImageViewerPlugin<DicomImageElement> container, MprView mprView) {
    Volume<?, ?> volume = mprView.getMprController().getVolume();
    MediaSeries<DicomImageElement> series = volume == null ? null : volume.getStack().getSeries();
    if (series == null) {
      return null;
    }
    mprView.getMprController().unlink();
    container.setSelectedAndGetFocus();
    View2d view2d = new View2d(eventManager);
    view2d.registerDefaultListeners();
    view2d.setSeries(series);
    if (!container.replaceView(mprView, view2d)) {
      view2d.disposeView();
      return null;
    }
    SwingUtilities.invokeLater(() -> container.setSelectedImagePaneFromFocus(view2d));
    return Objects.requireNonNull(view2d);
  }
}
