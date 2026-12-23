package org.pageseeder.bzadmin.log;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

import org.jspecify.annotations.Nullable;

/**
 * The summaries of request logs kept in memory, so that reading the trends again reads only the
 * files that changed: at most {@value #MAX_BYTES} bytes together, the least recently used leaving
 * first. A summary is found by the path of its file, and used while the size and the time last
 * modified of the file, and the time zone of the server, are those it was made with. A file that
 * grows, such as the log of today, is read again at most once every {@value #FRESH_SECONDS} seconds:
 * until then its summary is used, without the requests added since. Nothing is written to disk: the
 * summaries are lost on restart. They hold only counts and sketches.
 *
 * <p>Beta: may change while the Trends view is developed.
 */
@Beta
final class RequestTrends {

  /** The most bytes of the summaries kept together: 8 MiB. */
  static final long MAX_BYTES = 8L * 1024 * 1024;

  /** How long the summary of a file that grows is used without reading it again: 60 seconds. */
  static final long FRESH_SECONDS = 60;

  private static final RequestTrends CACHE = new RequestTrends(MAX_BYTES);

  private final long maxBytes;

  /** The time in nanoseconds, as {@link System#nanoTime()}. */
  private final LongSupplier clock;

  /** By path, in order of use: the least recently used first. */
  private final LinkedHashMap<Path, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);

  private long bytes = 0;

  RequestTrends(long maxBytes) {
    this(maxBytes, System::nanoTime);
  }

  RequestTrends(long maxBytes, LongSupplier clock) {
    this.maxBytes = maxBytes;
    this.clock = clock;
  }

  /** @return the summaries of the application. */
  static RequestTrends cache() {
    return CACHE;
  }

  /**
   * @param file The file, as listed for this request.
   * @param zone The time zone of the hours.
   * @return the summary of the file if it has not changed since it was made, or has only grown in
   *     the last {@value #FRESH_SECONDS} seconds, otherwise {@code null}.
   */
  synchronized @Nullable RequestTrend get(LogFile file, ZoneId zone) {
    Entry entry = this.entries.get(file.path());
    if (entry == null) return null;
    if (entry.matches(file, zone)) return entry.trend;
    long age = this.clock.getAsLong() - entry.made;
    if (entry.grew(file, zone) && age < TimeUnit.SECONDS.toNanos(FRESH_SECONDS)) return entry.trend;
    remove(file.path());
    return null;
  }

  /**
   * Keeps the summary of a file, unless it is larger than the cache. When the file changed while it
   * was read (its size is not the size listed), the summary is used only while it is fresh.
   *
   * @param file  The file, as listed for this request.
   * @param zone  The time zone of the hours.
   * @param trend The summary just made.
   */
  synchronized void put(LogFile file, ZoneId zone, RequestTrend trend) {
    remove(file.path());
    long memory = trend.memory();
    if (memory > this.maxBytes) return;
    boolean same = trend.size == file.size();
    this.entries.put(file.path(), new Entry(trend.size, same, file.modified(), zone, trend, memory, this.clock.getAsLong()));
    this.bytes += memory;
    Iterator<Map.Entry<Path, Entry>> eldest = this.entries.entrySet().iterator();
    while (this.bytes > this.maxBytes && eldest.hasNext()) {
      this.bytes -= eldest.next().getValue().memory;
      eldest.remove();
    }
  }

  private void remove(Path path) {
    Entry removed = this.entries.remove(path);
    if (removed != null) this.bytes -= removed.memory;
  }

  /** @return the number of summaries kept. */
  synchronized int size() {
    return this.entries.size();
  }

  /** @return about the bytes of the summaries kept. */
  synchronized long bytes() {
    return this.bytes;
  }

  synchronized void clear() {
    this.entries.clear();
    this.bytes = 0;
  }

  private static final class Entry {

    /** The size of the file read. */
    private final long size;

    /** Whether the file was the same when listed as when read: then its time last modified is known. */
    private final boolean same;

    /** The time last modified of the file as listed. */
    private final long modified;

    private final ZoneId zone;

    private final RequestTrend trend;

    private final long memory;

    /** When the summary was made, in nanoseconds of the clock. */
    private final long made;

    Entry(long size, boolean same, long modified, ZoneId zone, RequestTrend trend, long memory, long made) {
      this.size = size;
      this.same = same;
      this.modified = modified;
      this.zone = zone;
      this.trend = trend;
      this.memory = memory;
      this.made = made;
    }

    /** @return whether the file is the one read. */
    boolean matches(LogFile file, ZoneId zone) {
      return this.same && this.size == file.size() && this.modified == file.modified() && this.zone.equals(zone);
    }

    /** @return whether the file may be the one read with lines added: not smaller, nor older. */
    boolean grew(LogFile file, ZoneId zone) {
      return file.size() >= this.size && file.modified() >= this.modified && this.zone.equals(zone);
    }
  }

}
