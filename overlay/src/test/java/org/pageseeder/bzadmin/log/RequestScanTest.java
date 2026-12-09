package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.bzadmin.log.GzipReader.Stop;
import org.pageseeder.bzadmin.log.RequestStats.Row;

/**
 * Reading a request log into its counts and rows, with bounded work and memory.
 */
final class RequestScanTest {

  private static final int LINE_LENGTH = 8192;

  @TempDir
  Path dir;

  @Test
  void countsTheRequestsOfAFile() throws Exception {
    String text = String.join("\n",
        "2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started",
        line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "Mozilla/5.0"),
        line("192.0.2.2", "09/Dec/2026:00:20:00 +0000", "GET /b HTTP/1.1", 404, "Googlebot/2.1"),
        line("2001:db8::1", "09/Dec/2026:01:05:00 +0000", "GET /a HTTP/1.1", 404, "Mozilla/5.0"),
        line("proxy", "09/Dec/2026:03:00:00 +0000", "GET /c HTTP/1.1", 500, "-"),
        "192.0.2.9 - - [09/Dec/2026:03:30:00 +0000] \"GET /d HTTP/1.1\" 301 -",
        "") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan = text(write(text), stats, Long.MAX_VALUE);
    assertFalse(scan.partial());
    assertEquals(text.length(), scan.read);
    assertEquals(7, stats.lines(), "The empty line too");
    assertEquals(5, stats.recognized());
    assertEquals(5, stats.matched());
    assertEquals(2, stats.unrecognized().size());
    assertEquals(1, stats.unrecognized().get(0).n);
    assertEquals(1, stats.statuses()[200]);
    assertEquals(2, stats.statuses()[404]);
    assertEquals(List.of(Map.entry("192.0.2.0/24", 3L), Map.entry("2001:db8::/48", 1L)), stats.ranges.top(10));
    assertEquals(1, stats.notIp());
    assertEquals(List.of(Map.entry("Mozilla/5.0", 2L), Map.entry("-", 1L)), stats.agents.top(2));
    assertEquals(4, stats.agents.total(), "Only the extended lines have a User Agent");
    assertEquals(OffsetDateTime.parse("2026-12-09T00:10:00Z"), stats.first());
    assertEquals(OffsetDateTime.parse("2026-12-09T03:30:00Z"), stats.last());
    List<long[]> hours = stats.hours();
    assertEquals(4, hours.size(), "Every hour from the first to the last");
    assertEquals(List.of(2L, 1L, 0L, 2L), hours.stream().map(h -> h[1]).collect(java.util.stream.Collectors.toList()));
    List<Row> rows = stats.rows();
    assertEquals(5, rows.size());
    assertEquals(2, rows.get(0).n, "Line numbers from the start of the file");
    assertEquals("/d", rows.get(4).target);
    assertEquals(-1, rows.get(4).bytes);
    assertNull(rows.get(4).agent);
  }

  @Test
  void countsOnlyTheRequestsThatMatch() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "Mozilla/5.0") + "\n"
        + line("192.0.2.2", "09/Dec/2026:00:20:00 +0000", "GET /b HTTP/1.1", 404, "Googlebot/2.1") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.of("4xx", null, null), 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(2, stats.recognized());
    assertEquals(1, stats.matched());
    assertEquals(List.of(Map.entry("192.0.2.2", 1L)), stats.addresses.top(10));
    assertEquals(1, stats.rows().size());
  }

  @Test
  void readsTheLastBytesOfALargeFileFromALine() throws Exception {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 100; i++) text.append(line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /" + i + " HTTP/1.1", 200, "a")).append('\n');
    Path file = write(text.toString());
    long size = Files.size(file);
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan = text(file, stats, 1000);
    assertTrue(scan.partial());
    assertEquals(1000, scan.read);
    // The first line read starts after a line feed within the last 1000 bytes
    assertEquals('\n', text.charAt((int) scan.from - 1));
    assertTrue(scan.from > size - 1000);
    assertEquals(stats.lines(), stats.recognized(), "The partial line is dropped");
    assertEquals(0, stats.rows().get(0).n, "Line numbers are not known");
    assertEquals("/99", stats.rows().get(stats.rows().size() - 1).target);
  }

  @Test
  void startsAtTheLineThatStartsTheBytesRead() throws Exception {
    String one = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /1 HTTP/1.1", 200, "a") + "\n";
    String two = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /2 HTTP/1.1", 200, "a") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan = text(write(one + two), stats, two.length());
    assertEquals(one.length(), scan.from);
    assertEquals(1, stats.recognized(), "Not dropped: the byte before is a line feed");
  }

  @Test
  void doesNotCountALineBeingWritten() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "a") + "\r\n"
        + line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /b HTTP/1.1", 200, "a");
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(1, stats.lines());
    assertEquals(1, stats.recognized(), "Without its carriage return");
  }

  @Test
  void doesNotRecognizeALineThatWasCut() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /" + "x".repeat(10_000) + " HTTP/1.1", 200, "a") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(1, stats.lines());
    assertEquals(0, stats.recognized());
    assertEquals(RequestStats.UNRECOGNIZED_LENGTH + 1, stats.unrecognized().get(0).text.length(), "Cut, with an ellipsis");
  }

  @Test
  void cutsTheLongFieldsOfARow() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /" + "x".repeat(3000) + " HTTP/1.1", 200, "a".repeat(600)) + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    Row row = stats.rows().get(0);
    assertEquals(List.of("target", "agent"), row.cut);
    assertEquals(RequestStats.TARGET_LENGTH + 1, row.target.length());
    assertTrue(row.target.endsWith("…"));
    assertEquals(RequestStats.AGENT_LENGTH + 1, stats.agents.top(1).get(0).getKey().length(), "User Agents are counted cut");
  }

  @Test
  void keepsTheMostRecentRowsWithinTheirLimits() throws Exception {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 50; i++) text.append(line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /" + i + " HTTP/1.1", 200, "a")).append('\n');
    Path file = write(text.toString());
    RequestStats byNumber = new RequestStats(RequestFilter.NONE, 10, 1_000_000);
    text(file, byNumber, Long.MAX_VALUE);
    assertEquals(10, byNumber.rows().size());
    assertEquals("/40", byNumber.rows().get(0).target);
    assertEquals(0, byNumber.rowsDropped(), "Not dropped for their size");
    RequestStats bySize = new RequestStats(RequestFilter.NONE, 1000, 1000);
    text(file, bySize, Long.MAX_VALUE);
    assertTrue(bySize.rows().size() < 50);
    assertEquals(50 - bySize.rows().size(), bySize.rowsDropped());
    assertEquals("/49", bySize.rows().get(bySize.rows().size() - 1).target);
  }

  @Test
  void tracksALimitedNumberOfValues() {
    RequestStats.Counts counts = new RequestStats.Counts();
    for (int i = 0; i < RequestStats.MAX_VALUES; i++) counts.add("v" + i);
    assertFalse(counts.overflow());
    counts.add("v0");
    counts.add("new");
    assertTrue(counts.overflow());
    assertEquals(RequestStats.MAX_VALUES, counts.distinct());
    assertEquals(RequestStats.MAX_VALUES + 2, counts.total());
    assertEquals(Map.entry("v0", 2L), counts.top(1).get(0));
  }

  @Test
  void showsTheLastHoursAcrossMidnight() throws Exception {
    StringBuilder text = new StringBuilder();
    // Three days, one request an hour, in another offset
    for (int day = 7; day <= 9; day++) {
      for (int hour = 0; hour < 24; hour++) {
        text.append(line("192.0.2.1", String.format("%02d/Dec/2026:%02d:30:00 +1100", day, hour), "GET / HTTP/1.1", 200, "a")).append('\n');
      }
    }
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text.toString()), stats, Long.MAX_VALUE);
    List<long[]> hours = stats.hours();
    assertEquals(RequestStats.MAX_HOURS, hours.size());
    assertEquals(24, stats.hoursEarlier());
    assertEquals("+11:00", stats.offset().getId());
    assertTrue(hours.stream().allMatch(h -> h[1] == 1));
  }

  @Test
  void readsAnArchiveFromItsStart() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "a") + "\n"
        + line("192.0.2.2", "09/Dec/2026:00:10:00 +0000", "GET /b HTTP/1.1", 200, "a");
    Path file = dir.resolve("2026_12_09.request.log.gz");
    Files.write(file, gzip(text));
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan;
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      scan = RequestScan.compressed(channel, stats, LINE_LENGTH, 1_000_000, 1_000_000);
    }
    assertNull(scan.stopped);
    assertEquals(text.length(), scan.uncompressedSize);
    assertEquals(2, stats.recognized(), "The last line of an archive is complete");
    assertEquals(2, stats.rows().get(1).n);
  }

  @Test
  void stopsAnArchiveAtItsLimits() throws Exception {
    StringBuilder text = new StringBuilder();
    for (int i = 0; i < 1000; i++) text.append(line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "a")).append('\n');
    Path file = dir.resolve("big.log.gz");
    Files.write(file, gzip(text.toString()));
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan;
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      scan = RequestScan.compressed(channel, stats, LINE_LENGTH, 10_000, 1_000_000);
    }
    assertEquals(Stop.OUTPUT_LIMIT, scan.stopped);
    assertEquals(10_000, scan.read);
    assertEquals(-1, scan.uncompressedSize);
    assertEquals(text.length(), scan.reportedSize);
    assertTrue(stats.recognized() > 0);
    // Cut short: the lines before the cut are counted
    byte[] gzip = gzip(text.toString());
    Files.write(file, Arrays.copyOf(gzip, gzip.length / 2));
    RequestStats cut = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      scan = RequestScan.compressed(channel, cut, LINE_LENGTH, 1_000_000, 1_000_000);
    }
    assertEquals(Stop.ENDS_EARLY, scan.stopped);
    assertTrue(cut.recognized() > 0);
  }

  @Test
  void readsAFileThatIsNotGzip() throws Exception {
    Path file = write(line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "a") + "\n");
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan;
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      scan = RequestScan.compressed(channel, stats, LINE_LENGTH, 1_000_000, 1_000_000);
    }
    assertEquals(Stop.INVALID, scan.stopped);
    assertEquals(0, stats.lines());
  }

  static String line(String address, String time, String request, int status, String agent) {
    return address + " - - [" + time + "] \"" + request + "\" " + status + " 1234 \"-\" \"" + agent + "\"";
  }

  private Path write(String text) throws IOException {
    Path file = this.dir.resolve("2026_12_09.request.log");
    Files.writeString(file, text, StandardCharsets.UTF_8);
    return file;
  }

  private static RequestScan text(Path file, RequestStats stats, long maxBytes) throws IOException {
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      RequestScan scan = RequestScan.text(channel, stats, maxBytes, LINE_LENGTH);
      assertNotNull(scan);
      return scan;
    }
  }

  private static byte[] gzip(String text) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
      gzip.write(text.getBytes(StandardCharsets.UTF_8));
    }
    return bytes.toByteArray();
  }

}
