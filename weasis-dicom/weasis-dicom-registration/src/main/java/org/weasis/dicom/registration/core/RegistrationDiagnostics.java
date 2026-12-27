/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.registration.core;

import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.Arrays;
import org.itk.simple.Image;
import org.itk.simple.SimpleITK;
import org.itk.simple.VectorDouble;
import org.itk.simple.VectorUInt32;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes numbers about a registration run (geometry, intensity percentiles, poses, metrics, times)
 * to the log and to a text file next to it. It never writes patient identifiers.
 */
final class RegistrationDiagnostics {

  private static final Logger LOGGER = LoggerFactory.getLogger(RegistrationDiagnostics.class);
  private static final String FILE_NAME = "volreg-diagnostic.txt";
  private static final long MAX_FILE_BYTES = 2_000_000;

  private static volatile boolean fileEnabled;

  private RegistrationDiagnostics() {}

  /** Turns on the diagnostic file; the application does it when a registration starts. */
  static void enableFile() {
    fileEnabled = true;
  }

  /** Logs the message and appends it, with the time, to the diagnostic file. */
  static void note(Logger logger, String format, Object... args) {
    logger.info(format, args);
    append(format(format, args));
  }

  /** Fills the {} placeholders in order (the SLF4J helper is not exported to bundles). */
  static String format(String format, Object... args) {
    StringBuilder sb = new StringBuilder();
    int from = 0;
    for (Object arg : args) {
      int at = format.indexOf("{}", from);
      if (at < 0) {
        break;
      }
      sb.append(format, from, at).append(arg instanceof Object[] a ? Arrays.toString(a) : arg);
      from = at + 2;
    }
    return sb.append(format.substring(from)).toString();
  }

  static Path file() {
    return Path.of(System.getProperty("user.home", "."), ".weasis", "log", FILE_NAME);
  }

  private static synchronized void append(String message) {
    if (!fileEnabled) {
      return;
    }
    Path file = file();
    try {
      Files.createDirectories(file.getParent());
      if (Files.exists(file) && Files.size(file) > MAX_FILE_BYTES) {
        Files.delete(file);
      }
      Files.writeString(
          file,
          Instant.now() + "  " + message + System.lineSeparator(),
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE,
          StandardOpenOption.APPEND);
    } catch (IOException | RuntimeException e) {
      LOGGER.debug("Cannot write the registration diagnostic file", e);
    }
  }

  /** Size, spacing, origin, direction and intensity percentiles of a float32 volume. */
  static String describe(String name, Image image) {
    Image small = SimpleITK.shrink(image, new VectorUInt32(new long[] {4, 4, 4}));
    try {
      FloatBuffer buffer =
          small.getBufferAsByteBuffer().order(ByteOrder.nativeOrder()).asFloatBuffer();
      float[] values = new float[buffer.remaining()];
      buffer.get(values);
      Arrays.sort(values);
      long air = Arrays.stream(boxed(values)).filter(v -> v < -900).count();
      return String.format(
          "%s: size=%s spacing=%s origin=%s direction=%s min=%.0f p1=%.0f p50=%.0f p99=%.0f max=%.0f"
              + " below_-900=%.1f%%",
          name,
          list(image.getSize()),
          list(image.getSpacing()),
          list(image.getOrigin()),
          list(image.getDirection()),
          values[0],
          percentile(values, 0.01),
          percentile(values, 0.50),
          percentile(values, 0.99),
          values[values.length - 1],
          100.0 * air / values.length);
    } finally {
      small.delete();
    }
  }

  private static Float[] boxed(float[] values) {
    Float[] out = new Float[values.length];
    for (int i = 0; i < values.length; i++) {
      out[i] = values[i];
    }
    return out;
  }

  private static double percentile(float[] sorted, double q) {
    return sorted[(int) Math.min(sorted.length - 1, Math.round(q * (sorted.length - 1)))];
  }

  private static String list(VectorDouble v) {
    StringBuilder sb = new StringBuilder("[");
    for (int i = 0; i < v.size(); i++) {
      sb.append(i == 0 ? "" : ",").append(String.format("%.3f", v.get(i)));
    }
    return sb.append(']').toString();
  }

  private static String list(VectorUInt32 v) {
    StringBuilder sb = new StringBuilder("[");
    for (int i = 0; i < v.size(); i++) {
      sb.append(i == 0 ? "" : ",").append(v.get(i));
    }
    return sb.append(']').toString();
  }
}
