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
import java.nio.file.Path;
import java.util.ArrayList;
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
      List<List<String>> commands;
      if (register) {
        commands = registerCommands(currentExecutable());
      } else {
        commands = List.of(unregisterCommand());
      }
      for (List<String> command : commands) {
        int code = new ProcessBuilder(command).redirectErrorStream(true).start().waitFor();
        if (code != 0 && register) {
          LOGGER.error("The registry command failed with exit code {}", code);
          return OptionalInt.of(1);
        }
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

  /** The {@code reg add} commands that make {@code osirix://} links open {@code exe}. */
  static List<List<String>> registerCommands(Path exe) {
    String path = exe.toString();
    List<List<String>> commands = new ArrayList<>();
    commands.add(regAdd(KEY, null, "OsiriX link handler")); // NON-NLS
    commands.add(regAdd(KEY, "URL Protocol", "")); // NON-NLS
    commands.add(regAdd(KEY + "\\DefaultIcon", null, "\"" + path + "\",0")); // NON-NLS
    commands.add(
        regAdd(KEY + "\\shell\\open\\command", null, "\"" + path + "\" \"%1\"")); // NON-NLS
    return commands;
  }

  static List<String> unregisterCommand() {
    return List.of("reg", "delete", KEY, "/f"); // NON-NLS
  }

  private static List<String> regAdd(String key, String valueName, String data) {
    List<String> command = new ArrayList<>(List.of("reg", "add", key)); // NON-NLS
    if (valueName == null) {
      command.add("/ve");
    } else {
      command.addAll(List.of("/v", valueName));
    }
    command.addAll(List.of("/d", data, "/f"));
    return command;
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
