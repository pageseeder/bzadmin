package org.pageseeder.bzadmin.log;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.regex.Matcher;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;
import org.pageseeder.bzadmin.log.LogFiles.LogSource;

import org.jspecify.annotations.Nullable;

/**
 * The daily request logs of a source, the files whose name is the same but for its date: those of
 * {@code logs/2026_12_09.request.log} and {@code logs/2026_12_10.request.log.gz} are the series
 * {@code logs/*.request.log}. A request log has "request" or "access" in its name, as for the
 * selector of the Requests view; the date is the first valid date in its name, as for the day of its
 * hours ({@link GetRequestLog#dateInName(String)}).
 *
 * <p>A series has at most one file a day: a text file rather than an archive, then the first by
 * name. Files split by size on the same day form series of their own.
 *
 * <p>Beta: may change while the Trends view is developed.
 */
@Beta
final class RequestSeries {

  /** The key of the series: the name of the source, "/" and the name of its files with {@code *} for the date. */
  private final String key;

  /** The file of each day, by date. */
  private final NavigableMap<LocalDate, LogFile> days = new TreeMap<>();

  private RequestSeries(String key) {
    this.key = key;
  }

  /** @return the key of the series, such as {@code logs/*.request.log}. */
  String key() {
    return this.key;
  }

  /** @return the file of each day, in order of date. */
  NavigableMap<LocalDate, LogFile> days() {
    return Collections.unmodifiableNavigableMap(this.days);
  }

  /** @return the date of the most recent file. */
  LocalDate last() {
    return this.days.lastKey();
  }

  /**
   * @param sources The sources of log files, as listed.
   * @return the series of daily request logs in the files found, in the order of the sources and of
   *   the names, each with at least one file.
   */
  static List<RequestSeries> of(List<LogSource> sources) {
    Map<String, RequestSeries> series = new LinkedHashMap<>();
    for (LogSource source : sources) {
      for (LogFile file : source.found()) {
        Dated dated = dated(file.name());
        if (dated == null) continue;
        RequestSeries s = series.computeIfAbsent(source.name() + "/" + dated.pattern, RequestSeries::new);
        LogFile other = s.days.get(dated.date);
        if (other == null || (other.compressed() && !file.compressed())) s.days.put(dated.date, file);
      }
    }
    return new ArrayList<>(series.values());
  }

  /**
   * @param series The series.
   * @param key    The key of a series, from a request: only compared with those of the series.
   * @return the series with this key, otherwise the one with the most recent file (the first of them).
   */
  static @Nullable RequestSeries find(List<RequestSeries> series, @Nullable String key) {
    RequestSeries found = null;
    for (RequestSeries s : series) {
      if (s.key.equals(key)) return s;
      if (found == null || s.last().isAfter(found.last())) found = s;
    }
    return found;
  }

  /** The date in the name of a request log, and its name with {@code *} for the date and without {@code .gz}. */
  static final class Dated {

    final LocalDate date;

    final String pattern;

    Dated(LocalDate date, String pattern) {
      this.date = date;
      this.pattern = pattern;
    }
  }

  /**
   * @param name The name of a file.
   * @return its date and pattern when it is a request log with a valid date in its name, otherwise {@code null}.
   */
  static @Nullable Dated dated(String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    if (!lower.contains("request") && !lower.contains("access")) return null;
    Matcher m = GetRequestLog.DATE_IN_NAME.matcher(name);
    while (m.find()) {
      try {
        LocalDate date = LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
        String pattern = name.substring(0, m.start()) + "*" + name.substring(m.end());
        if (pattern.endsWith(".gz")) pattern = pattern.substring(0, pattern.length() - 3);
        return new Dated(date, pattern);
      } catch (DateTimeException ex) {
        // Such as February 31st: not a date
      }
    }
    return null;
  }

}
