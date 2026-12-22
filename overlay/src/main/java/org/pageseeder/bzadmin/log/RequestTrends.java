package org.pageseeder.bzadmin.log;

import java.nio.file.Path;
import java.time.ZoneId;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

import org.jspecify.annotations.Nullable;

/**
 * The summaries of request logs kept in memory, so that reading the trends again reads only the
 * files that changed: at most {@value #MAX_BYTES} bytes together, the least recently used leaving
 * first. A summary is found by the path of its file, and used only while the size and the time last
 * modified of the file, and the time zone of the server, are those it was made with. Nothing is
 * written to disk: the summaries are lost on restart. They hold only counts and sketches.
 *
 * <p>Beta: may change while the Trends view is developed.
 */
@Beta
final class RequestTrends {

  /** The most bytes of the summaries kept together: 8 MiB. */
  static final long MAX_BYTES = 8L * 1024 * 1024;

  private static final RequestTrends CACHE = new RequestTrends(MAX_BYTES);

  private final long maxBytes;

  /** By path, in order of use: the least recently used first. */
  private final LinkedHashMap<Path, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);

  private long bytes = 0;

  RequestTrends(long maxBytes) {
    this.maxBytes = maxBytes;
  }

  /** @return the summaries of the application. */
  static RequestTrends cache() {
    return CACHE;
  }

  /**
   * @param file The file, as listed for this request.
   * @param zone The time zone of the hours.
   * @return the summary of the file if it has not changed since it was made, otherwise {@code null}.
   */
  synchronized @Nullable RequestTrend get(LogFile file, ZoneId zone) {
    Entry entry = this.entries.get(file.path());
    if (entry == null) return null;
    if (entry.matches(file, zone)) return entry.trend;
    remove(file.path());
    return null;
  }

  /**
   * Keeps the summary of a file, unless the file changed while it was read (its size is not the
   * size listed) or the summary is larger than the cache.
   *
   * @param file  The file, as listed for this request.
   * @param zone  The time zone of the hours.
   * @param trend The summary just made.
   */
  synchronized void put(LogFile file, ZoneId zone, RequestTrend trend) {
    remove(file.path());
    long memory = trend.memory();
    if (trend.size != file.size() || memory > this.maxBytes) return;
    this.entries.put(file.path(), new Entry(file.size(), file.modified(), zone, trend, memory));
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

    private final long size;

    private final long modified;

    private final ZoneId zone;

    private final RequestTrend trend;

    private final long memory;

    Entry(long size, long modified, ZoneId zone, RequestTrend trend, long memory) {
      this.size = size;
      this.modified = modified;
      this.zone = zone;
      this.trend = trend;
      this.memory = memory;
    }

    boolean matches(LogFile file, ZoneId zone) {
      return this.size == file.size() && this.modified == file.modified() && this.zone.equals(zone);
    }
  }

}
