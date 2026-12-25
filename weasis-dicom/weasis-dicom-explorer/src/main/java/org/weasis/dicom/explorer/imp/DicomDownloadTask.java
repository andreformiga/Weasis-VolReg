/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.explorer.imp;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.weasis.core.api.explorer.ObservableEvent;
import org.weasis.core.api.gui.util.AppProperties;
import org.weasis.core.api.gui.util.GuiExecutor;
import org.weasis.core.api.net.ClosableURLConnection;
import org.weasis.core.api.net.NetworkUtil;
import org.weasis.core.api.net.URIUtils;
import org.weasis.core.api.net.URLParameters;
import org.weasis.core.ui.tp.raven.spinner.SpinnerProgress;
import org.weasis.dicom.explorer.DicomModel;
import org.weasis.dicom.explorer.Messages;
import org.weasis.dicom.explorer.exp.ExplorerTask;

/**
 * Downloads an exam (DICOM ZIP or one DICOM file) and opens it, with a cancellable entry in the
 * loading panel of the explorer. The bar shows a percentage when the server announces the size and
 * the amount received otherwise.
 */
class DicomDownloadTask extends ExplorerTask<Boolean, Void> {
  private static final Logger LOGGER = LoggerFactory.getLogger(DicomDownloadTask.class);
  private static final long UPDATE_INTERVAL_NANOS = 100_000_000L;
  private static final double MEGABYTE = 1024.0 * 1024.0;

  private final String uri;
  private final DicomModel dicomModel;

  DicomDownloadTask(String uri, DicomModel dicomModel) {
    super(Messages.getString("DicomZip.download.loading"), false);
    this.uri = uri;
    this.dicomModel = dicomModel;
  }

  void start() {
    dicomModel.firePropertyChange(
        new ObservableEvent(ObservableEvent.BasicAction.LOADING_START, dicomModel, null, this));
    DicomModel.LOADING_EXECUTOR.execute(this);
  }

  @Override
  protected Boolean doInBackground() {
    // The URI may carry an access code: only its host is logged.
    String host = DicomZipMediaIO.hostOf(uri);
    Path file;
    try {
      file = fetch();
    } catch (Exception e) {
      if (!isCancelled()) {
        LOGGER.error("Cannot download the DICOM ZIP from {}", host, e);
        DicomZipMediaIO.showError(Messages.getString("DicomZip.download.error") + " " + host);
      }
      return false;
    }
    if (isCancelled()) {
      return false;
    }
    updateBar(
        bar -> {
          bar.setIndeterminate(true);
          bar.setString(Messages.getString("DicomZip.download.opening"));
        });
    DicomZipMediaIO.openDownloaded(file, host, dicomModel);
    return true;
  }

  private Path fetch() throws Exception {
    URI u = new URI(uri);
    if ("file".equals(u.getScheme())) { // NON-NLS
      return URIUtils.toFile(u).toPath();
    }
    Path file = Files.createTempFile(AppProperties.APP_TEMP_DIR, "dicom_", ".zip"); // NON-NLS
    try (ClosableURLConnection connection =
        NetworkUtil.getUrlConnection(u.toURL(), URLParameters.DEFAULT)) {
      // Closing the connection is what interrupts a blocked read.
      addCancelListener(connection::close);
      try (InputStream in = connection.getInputStream();
          OutputStream out = Files.newOutputStream(file)) {
        copy(in, out, parseLength(connection.getHeaderField("Content-Length"))); // NON-NLS
      } finally {
        removeAllCancelListeners();
      }
    }
    return file;
  }

  private void copy(InputStream in, OutputStream out, long total) throws IOException {
    byte[] buffer = new byte[64 * 1024];
    long received = 0;
    long lastUpdate = 0;
    int n;
    while ((n = in.read(buffer)) >= 0) {
      if (isCancelled()) {
        throw new IOException("Cancelled");
      }
      out.write(buffer, 0, n);
      received += n;
      long now = System.nanoTime();
      if (now - lastUpdate > UPDATE_INTERVAL_NANOS) {
        lastUpdate = now;
        showProgress(received, total);
      }
    }
    showProgress(received, total);
  }

  /** The circular bar is small: it shows the short text, the tooltip the detail. */
  private void showProgress(long received, long total) {
    String detail = String.format(Locale.ROOT, "%.1f MB", received / MEGABYTE);
    if (total > 0) {
      int percent = (int) Math.min(100, received * 100 / total);
      String full = detail + String.format(Locale.ROOT, " / %.1f MB", total / MEGABYTE);
      updateBar(
          bar -> {
            bar.setIndeterminate(false);
            bar.setMaximum(100);
            bar.setValue(percent);
            bar.setString(percent + "%");
            bar.setToolTipText(full);
          });
    } else {
      String shortText = String.format(Locale.ROOT, "%.0f MB", received / MEGABYTE);
      updateBar(
          bar -> {
            bar.setString(shortText);
            bar.setToolTipText(detail);
          });
    }
  }

  private void updateBar(java.util.function.Consumer<SpinnerProgress> action) {
    GuiExecutor.execute(
        () -> {
          if (!isCancelled()) {
            action.accept(getBar());
          }
        });
  }

  private static long parseLength(String value) {
    try {
      return value == null ? -1 : Long.parseLong(value.trim());
    } catch (NumberFormatException e) {
      return -1;
    }
  }

  @Override
  protected void done() {
    removeAllCancelListeners();
    dicomModel.firePropertyChange(
        new ObservableEvent(ObservableEvent.BasicAction.LOADING_STOP, dicomModel, null, this));
  }
}
