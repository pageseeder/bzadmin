package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.output.JsonOutputAdapter;
import org.pageseeder.berlioz.output.XmlOutputAdapter;
import org.pageseeder.bzadmin.log.GzipReader.Stop;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

/**
 * The summary of a request log for trends: buckets, active clients, proxies, limits, output and cache.
 */
final class RequestTrendTest {

  private static final DateTimeFormatter NCSA = DateTimeFormatter.ofPattern("dd/MMM/yyyy:HH:mm:ss Z", Locale.ENGLISH);

  @TempDir
  Path dir;

  @Test
  void countsRequestsInFiveMinuteBuckets() throws Exception {
    RequestTrend trend = summarize(ZoneOffset.UTC,
        line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 100, "Mozilla/5.0"),
        line("203.0.113.1", "2026-12-09T00:04:59Z", 404, 50, "Mozilla/5.0"),
        line("203.0.113.2", "2026-12-09T00:05:00Z", 503, -1, "Googlebot/2.1"),
        line("203.0.113.3", "2026-12-09T00:06:00Z", 301, 10, "curl/8.0"),
        "2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started");
    assertEquals(5, trend.lines);
    assertEquals(4, trend.recognized);
    assertTrue(trend.complete());
    assertEquals(2, trend.buckets());
    assertEquals(Instant.parse("2026-12-09T00:00:00Z").getEpochSecond(), trend.bucketStart(0));
    assertEquals(Instant.parse("2026-12-09T00:05:00Z").getEpochSecond(), trend.bucketStart(1));
    assertEquals(2, trend.bucketCount(0, RequestTrend.COUNT));
    assertEquals(1, trend.bucketCount(0, RequestTrend.COUNT_2XX));
    assertEquals(1, trend.bucketCount(0, RequestTrend.COUNT_2XX + 2), "4xx");
    assertEquals(150, trend.bucketCount(0, RequestTrend.BYTES));
    assertEquals(0, trend.bucketCount(0, RequestTrend.ROBOTS));
    assertEquals(2, trend.bucketCount(1, RequestTrend.COUNT));
    assertEquals(1, trend.bucketCount(1, RequestTrend.COUNT_5XX));
    assertEquals(10, trend.bucketCount(1, RequestTrend.BYTES), "None for -");
    assertEquals(2, trend.bucketCount(1, RequestTrend.ROBOTS), "A robot and a tool");
    assertEquals(OffsetDateTime.parse("2026-12-09T00:00:00Z"), trend.first);
    assertEquals(OffsetDateTime.parse("2026-12-09T00:06:00Z"), trend.last);
  }

  @Test
  void countsActiveClientsByHourWithoutRobots() throws Exception {
    RequestTrend trend = summarize(ZoneOffset.UTC,
        line("203.0.113.1", "2026-12-09T00:01:00Z", 200, 1, "Mozilla/5.0"),
        line("203.0.113.1", "2026-12-09T00:50:00Z", 200, 1, "Mozilla/5.0"),
        line("203.0.113.1", "2026-12-09T00:51:00Z", 200, 1, "Safari/17"),
        line("203.0.113.2", "2026-12-09T00:52:00Z", 200, 1, "Googlebot/2.1"),
        line("203.0.113.4", "2026-12-09T00:53:00Z", 200, 1, "-"),
        "203.0.113.5 - - [09/Dec/2026:00:54:00 +0000] \"GET / HTTP/1.1\" 200 1",
        line("203.0.113.1", "2026-12-09T01:00:00Z", 200, 1, "Mozilla/5.0"),
        line("203.0.113.9", "2026-12-09T02:00:00Z", 200, 1, "curl/8.0"));
    assertEquals(2, trend.hours(), "No hour of robots and tools only");
    assertEquals(Instant.parse("2026-12-09T00:00:00Z").getEpochSecond(), trend.hourStart(0));
    assertEquals(4, trend.hourEstimate(0), "Two User Agents of one address, no User Agent, and NCSA");
    assertEquals(1, trend.hourEstimate(1));
    // The same client in both hours counts once in their union
    ClientSketch union = ClientSketch.fromBase64(trend.sketchBase64(0));
    union.merge(ClientSketch.fromBase64(trend.sketchBase64(1)));
    assertEquals(4, union.estimate());
  }

  /** Nepal is at +05:45: its hours start at a quarter past in UTC. */
  @Test
  void startsHoursInTheZoneOfTheServer() throws Exception {
    RequestTrend trend = summarize(ZoneId.of("Asia/Kathmandu"),
        line("203.0.113.1", "2026-12-09T00:10:00Z", 200, 1, "Mozilla/5.0"),
        line("203.0.113.2", "2026-12-09T00:20:00Z", 200, 1, "Mozilla/5.0"));
    assertEquals(2, trend.hours());
    assertEquals(Instant.parse("2026-12-08T23:15:00Z").getEpochSecond(), trend.hourStart(0), "05:00 in Kathmandu");
    assertEquals(Instant.parse("2026-12-09T00:15:00Z").getEpochSecond(), trend.hourStart(1), "06:00 in Kathmandu");
    assertEquals(Instant.parse("2026-12-09T00:10:00Z").getEpochSecond(), trend.bucketStart(0), "Buckets are instants");
  }

  /** Sydney goes back from 03:00 +11:00 to 02:00 +10:00 on 5 April 2026: two hours start at 02:00. */
  @Test
  void keepsTheRepeatedHourWhenClocksGoBack() throws Exception {
    ZoneId sydney = ZoneId.of("Australia/Sydney");
    RequestTrend trend = summarize(sydney,
        line("203.0.113.1", "2026-04-04T15:30:00Z", 200, 1, "Mozilla/5.0"),
        line("203.0.113.2", "2026-04-04T16:30:00Z", 200, 1, "Mozilla/5.0"));
    assertEquals(2, trend.hours());
    StringWriter xml = new StringWriter();
    try (XmlOutputAdapter out = new XmlOutputAdapter(xml)) {
      GetRequestTrend.write(trend, out);
    }
    assertTrue(xml.toString().contains("<hour start=\"2026-04-05T02:00:00+11:00\" estimate=\"1\">"), xml.toString());
    assertTrue(xml.toString().contains("<hour start=\"2026-04-05T02:00:00+10:00\" estimate=\"1\">"), xml.toString());
  }

  @Test
  void countsRequestsWithoutATime() throws Exception {
    RequestTrend trend = summarize(ZoneOffset.UTC,
        "203.0.113.1 - - [99/Xyz/2026:00:00:00 +0000] \"GET / HTTP/1.1\" 200 1 \"-\" \"a\"",
        line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a"));
    assertEquals(2, trend.recognized);
    assertEquals(1, trend.noTime);
    assertEquals(1, trend.bucketCount(0, RequestTrend.COUNT));
    assertTrue(trend.complete(), "Not counted, but read");
  }

  @Test
  void countsOtherBucketsOutside() throws Exception {
    StringBuilder text = new StringBuilder();
    Instant start = Instant.parse("2026-12-01T00:00:00Z");
    for (int i = 0; i <= TrendCounter.MAX_BUCKETS; i++) {
      text.append(line("203.0.113.1", start.plusSeconds(300L * i).toString(), 200, 1, "a")).append('\n');
    }
    RequestTrend trend = summarize(ZoneOffset.UTC, text.toString());
    assertEquals(TrendCounter.MAX_BUCKETS, trend.buckets());
    assertEquals(1, trend.outside);
    assertFalse(trend.complete());
  }

  @Test
  void countsOtherHoursOutside() throws Exception {
    StringBuilder text = new StringBuilder();
    Instant start = Instant.parse("2026-01-01T00:00:00Z");
    // One request every three hours: fewer buckets than the limit, more hours
    for (int i = 0; i <= TrendCounter.MAX_HOURS; i++) {
      text.append(line("203.0.113.1", start.plusSeconds(3 * 3600L * i).toString(), 200, 1, "a")).append('\n');
    }
    RequestTrend trend = summarize(ZoneOffset.UTC, text.toString());
    assertEquals(TrendCounter.MAX_HOURS, trend.hours());
    assertEquals(TrendCounter.MAX_HOURS, trend.buckets());
    assertEquals(1, trend.outside);
  }

  @Test
  void recognizesAProxy() throws Exception {
    String proxied = line("127.0.0.1", "2026-12-09T00:00:00Z", 200, 1, "a");
    String direct = line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a");
    assertEquals("127.0.0.1", summarize(ZoneOffset.UTC, proxied, proxied, proxied, direct).proxy);
    assertNull(summarize(ZoneOffset.UTC, proxied, proxied, direct, direct).proxy, "Half is not most");
    String other = line("10.0.0.2", "2026-12-09T00:00:00Z", 200, 1, "a");
    assertNull(summarize(ZoneOffset.UTC, proxied, other, proxied, other, direct).proxy, "Two internal addresses");
    String publicOnly = line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a");
    assertNull(summarize(ZoneOffset.UTC, publicOnly, publicOnly).proxy, "Not internal");
  }

  @Test
  void readsTheEndOfALargeFile() throws Exception {
    Path file = dir.resolve("2026_12_09.request.log");
    Files.writeString(file, line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a") + "\n"
        + line("203.0.113.1", "2026-12-09T00:10:00Z", 200, 1, "a") + "\n");
    TrendCounter counter = new TrendCounter(ZoneOffset.UTC);
    RequestScan scan;
    try (var channel = Files.newByteChannel(file)) {
      scan = RequestScan.text(channel, counter, Files.size(file) - 10, GetLogEntries.MAX_LINE_LENGTH);
    }
    RequestTrend trend = counter.toTrend(logFile(file), scan);
    assertTrue(trend.from > 0);
    assertFalse(trend.complete());
    assertEquals(1, trend.recognized);
  }

  @Test
  void readsAnArchive() throws Exception {
    Path file = dir.resolve("2026_12_08.request.log.gz");
    byte[] text = (line("203.0.113.1", "2026-12-08T00:00:00Z", 200, 1, "a") + "\n").getBytes(StandardCharsets.UTF_8);
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
      gzip.write(text);
    }
    Files.write(file, bytes.toByteArray());
    RequestTrend trend = GetRequestTrend.summarize(logFile(file), ZoneOffset.UTC);
    assertTrue(trend.compressed);
    assertNull(trend.stopped);
    assertTrue(trend.complete());
    // Cut short
    Files.write(file, java.util.Arrays.copyOf(bytes.toByteArray(), bytes.size() - 8));
    RequestTrend cut = GetRequestTrend.summarize(logFile(file), ZoneOffset.UTC);
    assertEquals(Stop.ENDS_EARLY, cut.stopped);
    assertFalse(cut.complete());
  }

  @Test
  void writesXmlAndJson() throws Exception {
    Path file = write("2026_12_09.request.log",
        line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 100, "Mozilla/5.0"),
        line("203.0.113.2", "2026-12-09T00:06:00Z", 404, 10, "Googlebot/2.1"));
    RequestTrend trend = GetRequestTrend.summarize(logFile(file), ZoneId.of("Australia/Sydney"));
    StringWriter xml = new StringWriter();
    try (XmlOutputAdapter out = new XmlOutputAdapter(xml)) {
      GetRequestTrend.write(trend, out);
    }
    String text = xml.toString();
    assertTrue(text.startsWith("<request-trend id=\"" + trend.id + "\" name=\"2026_12_09.request.log\" size=\"" + Files.size(file)
        + "\" read=\"" + Files.size(file) + "\" complete=\"true\" lines=\"2\" recognized=\"2\" no-time=\"0\" outside=\"0\""
        + " first=\"2026-12-09T11:00:00+11:00\" last=\"2026-12-09T11:06:00+11:00\" zone=\"Australia/Sydney\" step=\"300\">"), text);
    assertTrue(text.contains("<buckets><bucket start=\"2026-12-09T11:00:00+11:00\" count=\"1\" count-2xx=\"1\" count-3xx=\"0\""
        + " count-4xx=\"0\" count-5xx=\"0\" bytes=\"100\" robots=\"0\"/><bucket start=\"2026-12-09T11:05:00+11:00\""), text);
    assertTrue(text.contains("<clients precision=\"10\"><hour start=\"2026-12-09T11:00:00+11:00\" estimate=\"1\">" + trend.sketchBase64(0) + "</hour></clients>"), text);
    assertFalse(text.contains("203.0.113") || text.contains("Mozilla"), "No client data");

    StringWriter json = new StringWriter();
    try (JsonOutputAdapter out = new JsonOutputAdapter(json)) {
      GetRequestTrend.write(trend, out);
    }
    String j = json.toString();
    assertTrue(j.contains("\"noTime\":0"), j);
    assertTrue(j.contains("\"buckets\":{\"values\":[{\"start\":\"2026-12-09T11:00:00+11:00\",\"count\":1,\"count2xx\":1"), j);
    assertTrue(j.contains("\"clients\":{\"precision\":10,\"values\":[{\"start\":\"2026-12-09T11:00:00+11:00\",\"estimate\":1,\"sketch\":\""), j);
  }

  @Test
  void keepsSummariesWhileTheirFileIsTheSame() throws Exception {
    Path file = write("a.request.log", line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a"));
    long[] now = {0};
    RequestTrends cache = new RequestTrends(RequestTrends.MAX_BYTES, () -> now[0]);
    LogFile listed = logFile(file);
    RequestTrend trend = GetRequestTrend.summarize(listed, ZoneOffset.UTC);
    cache.put(listed, ZoneOffset.UTC, trend);
    assertEquals(1, cache.size());
    assertTrue(cache.bytes() > ClientSketch.REGISTER_COUNT);
    assertSame(trend, cache.get(logFile(file), ZoneOffset.UTC));
    assertNull(cache.get(logFile(file), ZoneId.of("Australia/Sydney")), "Another zone");

    cache.put(listed, ZoneOffset.UTC, trend);
    // Grown: the summary is used for a minute, then the file is read again
    Files.writeString(file, line("203.0.113.1", "2026-12-09T00:10:00Z", 200, 1, "a") + "\n", java.nio.file.StandardOpenOption.APPEND);
    now[0] = java.util.concurrent.TimeUnit.SECONDS.toNanos(59);
    assertSame(trend, cache.get(logFile(file), ZoneOffset.UTC), "Fresh");
    assertNull(cache.get(logFile(file), ZoneId.of("Australia/Sydney")), "Another zone");
    cache.put(listed, ZoneOffset.UTC, trend);
    now[0] = java.util.concurrent.TimeUnit.SECONDS.toNanos(120);
    assertNull(cache.get(logFile(file), ZoneOffset.UTC));
    assertEquals(0, cache.size());
    assertEquals(0, cache.bytes());
    // Replaced by a file of the same size
    LogFile grown = logFile(file);
    cache.put(grown, ZoneOffset.UTC, GetRequestTrend.summarize(grown, ZoneOffset.UTC));
    Files.setLastModifiedTime(file, FileTime.fromMillis(grown.modified() - 60_000));
    assertNull(cache.get(logFile(file), ZoneOffset.UTC));
    // Rotated: smaller, even while fresh
    cache.put(grown, ZoneOffset.UTC, GetRequestTrend.summarize(grown, ZoneOffset.UTC));
    Files.writeString(file, "");
    assertNull(cache.get(logFile(file), ZoneOffset.UTC), "Smaller");
  }

  @Test
  void keepsTheSummaryOfAFileThatChangedWhileItWasReadForAMinute() throws Exception {
    Path file = write("a.request.log", line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a"));
    LogFile listed = logFile(file);
    Files.writeString(file, line("203.0.113.1", "2026-12-09T00:10:00Z", 200, 1, "a") + "\n", java.nio.file.StandardOpenOption.APPEND);
    long[] now = {0};
    RequestTrends cache = new RequestTrends(RequestTrends.MAX_BYTES, () -> now[0]);
    RequestTrend trend = GetRequestTrend.summarize(listed, ZoneOffset.UTC);
    cache.put(listed, ZoneOffset.UTC, trend);
    assertSame(trend, cache.get(logFile(file), ZoneOffset.UTC), "The log being written, read again at most once a minute");
    now[0] = java.util.concurrent.TimeUnit.SECONDS.toNanos(RequestTrends.FRESH_SECONDS);
    assertNull(cache.get(logFile(file), ZoneOffset.UTC));
  }

  @Test
  void dropsTheLeastRecentlyUsedSummaries() throws Exception {
    List<LogFile> files = new java.util.ArrayList<>();
    List<RequestTrend> trends = new java.util.ArrayList<>();
    for (int i = 0; i < 3; i++) {
      Path file = dir.resolve(i + ".request.log");
      Files.writeString(file, line("203.0.113.1", "2026-12-09T00:00:00Z", 200, 1, "a") + "\n");
      files.add(logFile(file));
      trends.add(GetRequestTrend.summarize(files.get(i), ZoneOffset.UTC));
    }
    long each = trends.get(0).memory();
    RequestTrends cache = new RequestTrends(each * 2);
    cache.put(files.get(0), ZoneOffset.UTC, trends.get(0));
    cache.put(files.get(1), ZoneOffset.UTC, trends.get(1));
    assertNotNull(cache.get(files.get(0), ZoneOffset.UTC), "Now the most recently used");
    cache.put(files.get(2), ZoneOffset.UTC, trends.get(2));
    assertEquals(2, cache.size());
    assertTrue(cache.bytes() <= each * 2);
    assertNull(cache.get(files.get(1), ZoneOffset.UTC));
    assertNotNull(cache.get(files.get(0), ZoneOffset.UTC));
    assertNotNull(cache.get(files.get(2), ZoneOffset.UTC));
  }

  /** A daily file of 288 buckets with clients in each hour: about 50 KB. */
  @Test
  void keepsADayInAbout50Kilobytes() throws Exception {
    StringBuilder text = new StringBuilder();
    Instant start = Instant.parse("2026-12-09T00:00:00Z");
    for (int i = 0; i < 288; i++) text.append(line("203.0.113.1", start.plusSeconds(300L * i).toString(), 200, 1, "a")).append('\n');
    RequestTrend trend = summarize(ZoneOffset.UTC, text.toString());
    assertEquals(288, trend.buckets());
    assertEquals(24, trend.hours());
    assertTrue(trend.memory() > 40_000 && trend.memory() < 60_000, Long.toString(trend.memory()));
  }

  private RequestTrend summarize(ZoneId zone, String... lines) throws IOException {
    return GetRequestTrend.summarize(logFile(write("2026_12_09.request.log", lines)), zone);
  }

  private Path write(String name, String... lines) throws IOException {
    Path file = dir.resolve(name);
    Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    return file;
  }

  private static LogFile logFile(Path file) {
    LogFiles logs = LogFiles.of(List.of(file));
    return logs.list().get(0).files().get(0);
  }

  private static String line(String address, String instant, int status, long bytes, String agent) {
    String time = NCSA.format(OffsetDateTime.parse(instant).withOffsetSameInstant(ZoneOffset.UTC));
    return address + " - - [" + time + "] \"GET / HTTP/1.1\" " + status + " " + (bytes < 0 ? "-" : Long.toString(bytes))
        + " \"-\" \"" + agent + "\"";
  }

}
