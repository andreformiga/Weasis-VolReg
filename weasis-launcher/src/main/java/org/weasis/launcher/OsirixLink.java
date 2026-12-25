/*
 * Copyright (c) 2026 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.launcher;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;

/**
 * Translates the {@code osirix://?methodName=downloadURL&URL='<encoded url>'} links sent by PACS
 * web viewers ("export to OsiriX") into a {@code dicom:get -z} command.
 *
 * <p>A link comes from an arbitrary web page, so it is untrusted: only an http(s) download URL
 * without whitespace, quotes or control characters is accepted, and the URL is never logged in full
 * because it can carry an access code or patient data.
 */
public final class OsirixLink {
  private static final String PREFIX = "osirix://";
  private static final String METHOD_DOWNLOAD_URL = "downloadURL"; // NON-NLS

  private OsirixLink() {}

  public static boolean isOsirixLink(String arg) {
    return arg != null && arg.regionMatches(true, 0, PREFIX, 0, PREFIX.length());
  }

  /** Returns the {@code dicom:get} command for a supported link, or empty otherwise. */
  public static Optional<String> toCommand(String link) {
    return extractDownloadUrl(link).map(url -> "dicom:get -z \"" + url + "\""); // NON-NLS
  }

  /** Returns the download URL of a {@code downloadURL} link when it is a safe http(s) URL. */
  public static Optional<String> extractDownloadUrl(String link) {
    if (!isOsirixLink(link)) {
      return Optional.empty();
    }
    String query = link.substring(PREFIX.length());
    int q = query.indexOf('?');
    if (q < 0) {
      return Optional.empty();
    }
    String method = null;
    String url = null;
    for (String pair : query.substring(q + 1).split("&")) {
      int eq = pair.indexOf('=');
      if (eq <= 0) {
        continue;
      }
      String key = pair.substring(0, eq);
      String value = pair.substring(eq + 1);
      if ("methodName".equalsIgnoreCase(key)) { // NON-NLS
        method = decode(value);
      } else if ("URL".equalsIgnoreCase(key)) {
        url = stripQuotes(value);
      }
    }
    if (!METHOD_DOWNLOAD_URL.equalsIgnoreCase(method) || url == null) {
      return Optional.empty();
    }
    String decoded = decode(url);
    return isSafeHttpUrl(decoded) ? Optional.of(decoded) : Optional.empty();
  }

  /** A description of the link that is safe to log: no query, no path. */
  public static String redact(String link) {
    return extractDownloadUrl(link)
        .map(OsirixLink::hostOf)
        .map(host -> PREFIX + "downloadURL, host=" + host) // NON-NLS
        .orElse(PREFIX + "(unsupported)"); // NON-NLS
  }

  private static String stripQuotes(String value) {
    String v = value;
    // The page wraps the encoded URL in single quotes, sometimes themselves percent-encoded.
    for (String quote : new String[] {"'", "%27"}) {
      if (v.startsWith(quote)) {
        v = v.substring(quote.length());
      }
      if (v.endsWith(quote)) {
        v = v.substring(0, v.length() - quote.length());
      }
    }
    return v;
  }

  private static String decode(String value) {
    try {
      return URLDecoder.decode(value, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      return "";
    }
  }

  private static boolean isSafeHttpUrl(String url) {
    if (url.isEmpty()
        || url.chars().anyMatch(c -> c <= ' ' || c == '"' || c == '\'' || c == '\\' || c == 0x7f)) {
      return false;
    }
    String host = hostOf(url);
    return !host.isEmpty();
  }

  private static String hostOf(String url) {
    try {
      URI uri = new URI(url);
      String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
      if (("http".equals(scheme) || "https".equals(scheme)) && uri.getHost() != null) { // NON-NLS
        return uri.getHost();
      }
    } catch (URISyntaxException e) {
      // not a valid URI
    }
    return "";
  }
}
