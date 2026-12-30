/*
 * Copyright (c) 2025 Weasis Team and other contributors.
 *
 * This program and the accompanying materials are made available under the terms of the Eclipse
 * Public License 2.0 which is available at https://www.eclipse.org/legal/epl-2.0, or the Apache
 * License, Version 2.0 which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * SPDX-License-Identifier: EPL-2.0 OR Apache-2.0
 */
package org.weasis.dicom.viewer2d.fusion;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import org.dcm4che3.data.Tag;
import org.weasis.core.api.media.data.MediaSeries;
import org.weasis.core.api.media.data.MediaSeriesGroup;
import org.weasis.core.api.media.data.TagReadable;
import org.weasis.dicom.codec.DicomImageElement;
import org.weasis.dicom.codec.TagD;
import org.weasis.dicom.explorer.DicomModel;
import org.weasis.dicom.viewer2d.InfoLayer;
import org.weasis.dicom.viewer2d.Messages;

/** Exam date and time of the series of a registered pair, and how far apart the exams are. */
public final class RegisteredDates {
  private static final int[] DATE_TAGS = {
    Tag.AcquisitionDate, Tag.ContentDate, Tag.SeriesDate, Tag.StudyDate
  };
  private static final int[] TIME_TAGS = {
    Tag.AcquisitionTime, Tag.ContentTime, Tag.SeriesTime, Tag.StudyTime
  };
  private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
  private static final DateTimeFormatter DATE_TIME =
      DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

  private RegisteredDates() {}

  /** Date, and time when the exam has one. */
  public record Exam(LocalDate date, LocalTime time) {
    public String text() {
      return time == null ? DATE.format(date) : DATE_TIME.format(LocalDateTime.of(date, time));
    }
  }

  /**
   * @param direction -1 when the registered exam is older than the fixed one, 1 when newer, 0 when
   *     the same or unknown
   */
  public record Line(String text, int direction) {}

  /** Line of the registered series: its exam date and time, then the offset from the fixed one. */
  public static Optional<Line> line(FusionController.SeriesPair pair) {
    Exam moving = examOf(pair.moving());
    if (moving == null) {
      return Optional.empty();
    }
    Exam fixed = examOf(pair.fixed());
    if (fixed == null) {
      return Optional.of(new Line(moving.text(), 0));
    }
    String offset = offset(fixed, moving);
    int direction = offset.startsWith("-") ? -1 : offset.startsWith("+") ? 1 : 0;
    return Optional.of(new Line(moving.text() + " (" + offset + ")", direction));
  }

  /** Signed days and hours from the fixed exam to the moving one; days only without both times. */
  public static String offset(Exam fixed, Exam moving) {
    if (fixed.time() == null || moving.time() == null) {
      return daysText(ChronoUnit.DAYS.between(fixed.date(), moving.date()));
    }
    Duration gap =
        Duration.between(
            LocalDateTime.of(fixed.date(), fixed.time()),
            LocalDateTime.of(moving.date(), moving.time()));
    long days = gap.abs().toDays();
    int hours = gap.abs().toHoursPart();
    String sign = gap.isNegative() ? "-" : "+";
    if (days == 0 && hours == 0) {
      return daysText(0);
    }
    return sign
        + (days > 0 ? count("day", days) + (hours > 0 ? " " : "") : "")
        + (hours > 0 ? count("hour", hours) : "");
  }

  private static String daysText(long days) {
    return (days < 0 ? "-" : "+") + count("day", Math.abs(days));
  }

  private static String count(String unit, long n) {
    String key = "RegisteredDates." + unit + (n == 1 ? "" : "s");
    return Messages.getString(key).formatted(n);
  }

  private static Exam examOf(MediaSeries<DicomImageElement> series) {
    if (series == null) {
      return null;
    }
    MediaSeriesGroup study = InfoLayer.getParent(series, DicomModel.study);
    TagReadable[] sources = {
      series.getMedia(MediaSeries.MEDIA_POSITION.FIRST, null, null), series, study
    };
    LocalDate date = find(sources, DATE_TAGS, LocalDate.class);
    return date == null ? null : new Exam(date, find(sources, TIME_TAGS, LocalTime.class));
  }

  private static <T> T find(TagReadable[] sources, int[] tags, Class<T> type) {
    for (int tag : tags) {
      for (TagReadable source : sources) {
        if (source != null && TagD.getTagValue(source, tag, type) instanceof T value) {
          return value;
        }
      }
    }
    return null;
  }
}
