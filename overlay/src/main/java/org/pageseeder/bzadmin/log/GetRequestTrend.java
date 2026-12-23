package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.NoSuchFileException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.OutputWriter.ContextOption;
import org.pageseeder.berlioz.output.OutputWriter.FieldOption;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

import org.jspecify.annotations.Nullable;

/**
 * Summarizes a log file listed by {@link ListLogFiles} as a request log, for trends over several
 * days: the requests in 5-minute buckets, and an estimate of the active clients of each hour. Lines
 * are read and recognized as by {@link GetRequestLog}, without filters.
 *
 * <p><b>Beta.</b> The output may change in a later version, when the Trends view of the Logs page uses
 * it. Like the other generators of the admin pages, it is designed for those pages.
 *
 * <p>The work is bounded: the last {@value AnalysisLimit#MAX_MIB} MiB of a text file, or an archive
 * from its start up to {@value AnalysisLimit#MAX_MIB} MiB of text and of compressed data, whatever
 * the limit of a detailed analysis; lines of at most {@value GetLogEntries#MAX_LINE_LENGTH}
 * characters; at most {@value TrendCounter#MAX_BUCKETS} buckets and {@value TrendCounter#MAX_HOURS}
 * hours with clients; and the analysis permits shared with {@link GetRequestLog}. Summaries are kept
 * in memory by {@link RequestTrends} while their file has not changed, so the same file is not read
 * again; they hold counts and sketches only.
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li>{@code id}: the log file, as listed; without it, {@code <no-log reason="no-file"/>} with a 200,
 *     and nothing is read</li>
 * </ul>
 *
 * <pre>{@code
 * <request-trend id="0123456789abcdef" name="2026_12_09.request.log" size="314572800" read="314572800"
 *                complete="true" lines="1172400" recognized="1172396" no-time="0" outside="0"
 *                first="2026-12-09T00:00:02+11:00" last="2026-12-09T23:59:58+11:00"
 *                zone="Australia/Sydney" step="300">
 *   <buckets>
 *     <bucket start="2026-12-09T00:00:00+11:00" count="410" count-2xx="380" count-3xx="10"
 *             count-4xx="20" count-5xx="0" bytes="5123456" robots="52"/>
 *   </buckets>
 *   <clients precision="10">
 *     <hour start="2026-12-09T00:00:00+11:00" estimate="1240">AAMBAgAF...</hour>
 *   </clients>
 * </request-trend>
 * }</pre>
 *
 * <p>Times are in the time zone of the server. Only buckets with requests are written, in order.
 * {@code bytes} are the bytes sent as logged; {@code robots} the requests of robots and tools. An
 * archive adds {@code compressed} and, when it stopped before its end, {@code stopped}; a text file
 * not read from its start adds {@code from}. {@code complete} is false then, and when requests are
 * in {@code outside}: those whose bucket or hour could not be kept. {@code no-time} are the requests
 * whose time does not parse.
 *
 * <p>{@code clients} has the hours with active clients, a client being a distinct pair of address and
 * User Agent, robots and tools excluded. The text of an hour is its {@link ClientSketch} in Base64:
 * the sketch of several hours or files is the largest value of each register, so that a client
 * counts once; the numbers of hours must not be added. {@code estimate} is that of the hour alone.
 * {@code proxy} is the internal address of more than half of the requests, as for
 * {@link GetRequestLog}: the clients then mean nothing.
 *
 * <p>Errors: {@code <no-log id="..."/>} with a 404 for an unknown file, {@code <no-log reason="busy"/>}
 * with a 503 when too many log files are read.
 *
 * @author Christophe Lauret
 * @version 0.14.3
 * @since 0.14.3
 */
@Beta
public final class GetRequestTrend implements Generator {

  private static final String VALUES = "values";

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    String id = req.getParameter("id");
    if (id == null) return noLog(null, "no-file", ContentStatus.OK, out);
    LogFile file = LogFiles.fromSettings().find(id);
    if (file == null) return noLog(id, null, ContentStatus.NOT_FOUND, out);
    RequestTrend trend;
    try {
      trend = load(file, ZoneId.systemDefault());
    } catch (NoSuchFileException ex) {
      // Deleted or replaced by a link since it was listed
      return noLog(id, null, ContentStatus.NOT_FOUND, out);
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    }
    if (trend == null) return noLog(id, "busy", ContentStatus.SERVICE_UNAVAILABLE, out);
    write(trend, out);
    return Response.ok();
  }

  /**
   * The summary of a file: from the cache while the file is unchanged, or has grown in the last
   * minute ({@link RequestTrends}), otherwise read under an
   * analysis permit and kept in the cache.
   *
   * @param file The file.
   * @param zone The time zone of the hours.
   * @return its summary, or {@code null} when too many log files are being read.
   * @throws NoSuchFileException when the file was deleted or replaced by a link since it was listed.
   */
  static @Nullable RequestTrend load(LogFile file, ZoneId zone) throws IOException {
    RequestTrends cache = RequestTrends.cache();
    RequestTrend trend = cache.get(file, zone);
    if (trend != null) return trend;
    if (!LogReads.acquireAnalysis()) return null;
    try {
      trend = summarize(file, zone);
    } finally {
      LogReads.releaseAnalysis();
    }
    cache.put(file, zone, trend);
    return trend;
  }

  /**
   * Reads a file into its summary, without a permit or the cache.
   *
   * @param file The file.
   * @param zone The time zone of the hours.
   * @return its summary.
   */
  static RequestTrend summarize(LogFile file, ZoneId zone) throws IOException {
    TrendCounter counter = new TrendCounter(zone);
    long limit = AnalysisLimit.MAX_BYTES;
    RequestScan scan;
    try (SeekableByteChannel channel = file.open()) {
      scan = file.compressed()
          ? RequestScan.compressed(channel, counter, GetLogEntries.MAX_LINE_LENGTH, limit, limit)
          : RequestScan.text(channel, counter, limit, GetLogEntries.MAX_LINE_LENGTH);
    }
    return counter.toTrend(file, scan);
  }

  static void write(RequestTrend trend, OutputWriter out) {
    ZoneId zone = trend.zone;
    out.startObject("request-trend");
    out.field("id", trend.id);
    out.field("name", trend.name);
    out.field("size", trend.size);
    out.field("read", trend.read);
    if (trend.compressed) {
      out.field("compressed", true);
      if (trend.stopped != null) out.field("stopped", trend.stopped.toString());
    }
    if (trend.from > 0) out.field("from", trend.from);
    out.field("complete", trend.complete());
    out.field("lines", trend.lines);
    out.field("recognized", trend.recognized);
    out.field("no-time", trend.noTime);
    out.field("outside", trend.outside);
    if (trend.first != null) out.field("first", GetRequestLog.time(trend.first, zone));
    if (trend.last != null) out.field("last", GetRequestLog.time(trend.last, zone));
    out.field("zone", zone.getId());
    out.field("step", RequestTrend.STEP);
    if (trend.proxy != null) out.field("proxy", trend.proxy);

    out.startObject("buckets");
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    for (int i = 0; i < trend.buckets(); i++) {
      out.startObject("bucket");
      out.field("start", time(trend.bucketStart(i), zone));
      out.field("count", trend.bucketCount(i, RequestTrend.COUNT));
      for (int type = 2; type <= 5; type++) out.field("count-" + type + "xx", trend.bucketCount(i, RequestTrend.COUNT_2XX + type - 2));
      out.field("bytes", trend.bucketCount(i, RequestTrend.BYTES));
      out.field("robots", trend.bucketCount(i, RequestTrend.ROBOTS));
      out.endObject();
    }
    out.endArray();
    out.endObject();

    out.startObject("clients");
    out.field("precision", ClientSketch.PRECISION);
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    for (int i = 0; i < trend.hours(); i++) {
      out.startObject("hour");
      out.field("start", time(trend.hourStart(i), zone));
      out.field("estimate", trend.hourEstimate(i));
      out.field("sketch", trend.sketchBase64(i), FieldOption.XML_TEXT);
      out.endObject();
    }
    out.endArray();
    out.endObject();

    out.endObject();
  }

  /** @return an instant in seconds from the epoch, in the zone. */
  private static String time(long second, ZoneId zone) {
    return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(OffsetDateTime.ofInstant(Instant.ofEpochSecond(second), zone));
  }

  private static Response noLog(@Nullable String id, @Nullable String reason, ContentStatus status, OutputWriter out) {
    out.startObject("no-log");
    if (id != null) out.field("id", id);
    if (reason != null) out.field("reason", reason);
    out.endObject();
    return Response.status(status);
  }

}
