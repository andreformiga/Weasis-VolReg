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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.weasis.core.ui.editor.image.ImageViewerPlugin;
import org.weasis.core.ui.editor.image.ViewCanvas;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.viewer2d.EventManager;

/**
 * Shows a registered pair as two MPR planes of the same grid, linked so that a rotation, scroll or
 * move on one is applied to the other. The moving series is already reconstructed on the fixed
 * grid, so the same plane of both is the same physical plane, which the registration matrix put
 * there.
 */
public final class RegisteredMpr {
  private static final Logger LOGGER = LoggerFactory.getLogger(RegisteredMpr.class);

  private RegisteredMpr() {}

  public static void open(
      EventManager eventManager,
      ImageViewerPlugin<DicomImageElement> container,
      ViewCanvas<DicomImageElement> fixedView,
      ViewCanvas<DicomImageElement> reconstructedView) {
    if (!InPlaceMpr.canOpen(fixedView) || !InPlaceMpr.canOpen(reconstructedView)) {
      return;
    }
    MprView[] views = new MprView[2];
    AtomicInteger ready = new AtomicInteger();
    InPlaceMpr.open(
        eventManager, container, fixedView, view -> linkWhenReady(views, 0, view, ready));
    InPlaceMpr.open(
        eventManager, container, reconstructedView, view -> linkWhenReady(views, 1, view, ready));
  }

  /** Appends the sizes and voxel steps of a pair that could not be linked, numbers only. */
  private static void writeDiagnostic(Volume<?, ?> a, Volume<?, ?> b) {
    if (a == null || b == null) {
      return;
    }
    String line =
        "unlinked pair: size %s and %s, voxel step %s and %s, basic %s and %s%n"
            .formatted(
                a.getSize(),
                b.getSize(),
                a.getPixelRatio(),
                b.getPixelRatio(),
                a.isBasic(),
                b.isBasic());
    Path file =
        Path.of(
            System.getProperty("user.home"), ".weasis", "log", "volreg-diagnostic.txt"); // NON-NLS
    try {
      Files.createDirectories(file.getParent());
      Files.writeString(
          file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    } catch (IOException e) {
      LOGGER.debug("Cannot write the diagnostic of an unlinked pair", e);
    }
  }

  private static void linkWhenReady(MprView[] views, int index, MprView view, AtomicInteger ready) {
    views[index] = view;
    if (ready.incrementAndGet() < views.length) {
      return;
    }
    if (!MprController.link(views[0].getMprController(), views[1].getMprController())) {
      var a = views[0].getMprController().getVolume();
      var b = views[1].getMprController().getVolume();
      // Sizes and voxel steps only, no patient data
      LOGGER.warn(
          "The registered pair does not share a grid, its planes are not linked: size {} and {},"
              + " voxel step {} and {}, basic {} and {}",
          a == null ? null : a.getSize(),
          b == null ? null : b.getSize(),
          a == null ? null : a.getPixelRatio(),
          b == null ? null : b.getPixelRatio(),
          a != null && a.isBasic(),
          b != null && b.isBasic());
      writeDiagnostic(a, b);
      return;
    }
    // The crosshair tool is available once the planes are linked
    var eventManager = EventManager.getInstance();
    var selected = eventManager.getSelectedViewPane();
    if (selected == views[0] || selected == views[1]) {
      eventManager.updateComponentsListener(selected);
    }
  }
}
