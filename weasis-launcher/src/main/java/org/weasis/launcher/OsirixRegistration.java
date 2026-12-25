/*
 * Copyright (c) 2009-2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.OptionalInt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Registers or removes the {@code osirix://} link handler of this copy of Weasis for the current
 * Windows user (HKCU, no administrator rights), from the command line of the launcher.
 *
 * <p>It is done by the application and not by a shipped script: a {@code .bat} file that writes a
 * URL protocol handler in the registry is flagged by antivirus heuristics, which blocks the whole
 * download.
 */
public final class OsirixRegistration {
  private static final Logger LOGGER = LoggerFactory.getLogger(OsirixRegistration.class);

  public static final String REGISTER_ARG = "--register-osirix-links"; // NON-NLS
  public static final String UNREGISTER_ARG = "--unregister-osirix-links"; // NON-NLS

  private static final String KEY = "HKCU\\Software\\Classes\\osirix"; // NON-NLS

  private OsirixRegistration() {}

  /** Runs the registration when the only argument asks for it; returns the exit code if so. */
  public static OptionalInt run(String[] args) {
    if (args == null || args.length != 1) {
      return OptionalInt.empty();
    }
    boolean register = REGISTER_ARG.equals(args[0]);
    if (!register && !UNREGISTER_ARG.equals(args[0])) {
      return OptionalInt.empty();
    }
    if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("win")) { // NON-NLS
      LOGGER.error("The osirix:// registration is only available on Windows");
      return OptionalInt.of(2);
    }
    try {
      int code = register ? register(currentExecutable()) : exec(unregisterCommand());
      if (register && code != 0) {
        LOGGER.error("The registry command failed with exit code {}", code);
        return OptionalInt.of(1);
      }
      LOGGER.info("osirix:// links {}", register ? "registered" : "unregistered"); // NON-NLS
      return OptionalInt.of(0);
    } catch (IOException | RuntimeException e) {
      LOGGER.error("Cannot change the osirix:// registration", e);
      return OptionalInt.of(1);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return OptionalInt.of(1);
    }
  }

  // A .reg file avoids the quoting of the command line, which Windows applies to arguments that
  // both start and end with a quote.
  private static int register(Path exe) throws IOException, InterruptedException {
    Path file = Files.createTempFile("weasis-osirix", ".reg"); // NON-NLS
    try {
      Files.write(file, registryFile(exe).getBytes(StandardCharsets.UTF_16LE));
      return exec(List.of("reg", "import", file.toString())); // NON-NLS
    } finally {
      Files.deleteIfExists(file);
    }
  }

  private static int exec(List<String> command) throws IOException, InterruptedException {
    Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    int code = process.waitFor();
    if (code != 0) {
      LOGGER.error("{} returned {}: {}", command.getFirst(), code, output.strip());
    }
    return code;
  }

  /** The registry file (UTF-16LE, with a byte order mark) that makes osirix:// open {@code exe}. */
  static String registryFile(Path exe) {
    String path = exe.toString().replace("\\", "\\\\");
    return "\uFEFFWindows Registry Editor Version 5.00\r\n\r\n" // NON-NLS
        + "[HKEY_CURRENT_USER\\Software\\Classes\\osirix]\r\n" // NON-NLS
        + "@=\"OsiriX link handler\"\r\n" // NON-NLS
        + "\"URL Protocol\"=\"\"\r\n\r\n" // NON-NLS
        + "[HKEY_CURRENT_USER\\Software\\Classes\\osirix\\DefaultIcon]\r\n" // NON-NLS
        + "@=\"\\\""
        + path
        + "\\\",0\"\r\n\r\n" // NON-NLS
        + "[HKEY_CURRENT_USER\\Software\\Classes\\osirix\\shell\\open\\command]\r\n" // NON-NLS
        + "@=\"\\\""
        + path
        + "\\\" \\\"%1\\\"\"\r\n"; // NON-NLS
  }

  static List<String> unregisterCommand() {
    return List.of("reg", "delete", KEY, "/f"); // NON-NLS
  }

  private static Path currentExecutable() throws IOException {
    // Set by the jpackage launcher: the path of Weasis.exe.
    String appPath = System.getProperty("jpackage.app-path"); // NON-NLS
    if (appPath != null && !appPath.isBlank()) {
      return Path.of(appPath);
    }
    return ProcessHandle.current()
        .info()
        .command()
        .map(Path::of)
        .orElseThrow(() -> new IOException("Cannot find the path of the launcher"));
  }
}
