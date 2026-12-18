package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.pageseeder.bzadmin.log.GzipReader.Stop;
import org.pageseeder.bzadmin.log.RequestStats.Row;

/**
 * Reading a request log into its counts and rows, with bounded work and memory.
 */
final class RequestScanTest {

  private static final int LINE_LENGTH = 8192;

  @TempDir
  Path dir;

  /** Lines of each format, a line that is not a request and an empty line. */
  private static final String REQUESTS = String.join("\n",
      "2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started",
      line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "Mozilla/5.0"),
      line("192.0.2.2", "09/Dec/2026:00:20:00 +0000", "GET /b HTTP/1.1", 404, "Googlebot/2.1"),
      line("2001:db8::1", "09/Dec/2026:01:05:00 +0000", "GET /a HTTP/1.1", 404, "Mozilla/5.0"),
      line("proxy", "09/Dec/2026:03:00:00 +0000", "GET /c HTTP/1.1", 500, "-"),
      "192.0.2.9 - - [09/Dec/2026:03:30:00 +0000] \"GET /d HTTP/1.1\" 301 -",
      "") + "\n";

  @Test
  void countsTheRequestsOfAFile() throws Exception {
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan = text(write(REQUESTS), stats, Long.MAX_VALUE);
    assertFalse(scan.partial());
    assertEquals(REQUESTS.length(), scan.read);
    assertEquals(7, stats.lines(), "The empty line too");
    assertEquals(5, stats.recognized());
    assertEquals(List.of(Map.entry(RequestLine.Format.EXTENDED_NCSA, 4L), Map.entry(RequestLine.Format.NCSA, 1L)), stats.formats(), "The most common first");
    assertEquals(5, stats.matched());
    assertEquals(2, stats.unrecognized().size());
    assertEquals(1, stats.unrecognized().get(0).n);
    assertEquals(1, stats.statuses()[200]);
    assertEquals(2, stats.statuses()[404]);
    assertEquals(List.of(Map.entry("192.0.2.0/24", 3L), Map.entry("2001:db8::/48", 1L)), stats.ranges.top(10));
    assertEquals(1, stats.notIp());
    assertEquals(List.of(Map.entry("Mozilla/5.0", 2L), Map.entry("-", 1L)), stats.agents.top(2));
    assertEquals(4, stats.agents.total(), "Only the extended lines have a User Agent");
    assertEquals(List.of(Map.entry("Other browser", 2L), Map.entry("-", 1L), Map.entry("Googlebot", 1L)), stats.agentGroups.top(10));
    assertEquals(AgentGroup.Kind.BOT, stats.agentKind("Googlebot"));
  }

  @Test
  void putsTheMostCommonFormatFirst() throws Exception {
    String ncsa = "192.0.2.9 - - [09/Dec/2026:03:30:00 +0000] \"GET /d HTTP/1.1\" 301 -\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "a") + "\n" + ncsa + ncsa), stats, Long.MAX_VALUE);
    assertEquals(List.of(Map.entry(RequestLine.Format.NCSA, 2L), Map.entry(RequestLine.Format.EXTENDED_NCSA, 1L)), stats.formats());
  }

  @Test
  void countsTheRequestsOfAFileByHour() throws Exception {
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(REQUESTS), stats, Long.MAX_VALUE);
    assertEquals(OffsetDateTime.parse("2026-12-09T00:10:00Z"), stats.first());
    assertEquals(OffsetDateTime.parse("2026-12-09T03:30:00Z"), stats.last());
    List<long[]> hours = stats.hours();
    assertEquals(RequestStats.MAX_HOURS, hours.size(), "Every hour of the day");
    assertEquals(List.of(2L, 1L, 0L, 2L), hours.subList(0, 4).stream().map(h -> h[1]).collect(java.util.stream.Collectors.toList()));
    assertTrue(hours.subList(4, 24).stream().allMatch(h -> h[1] == 0));
    assertArrayEquals(new long[]{2, 1, 0, 1, 0}, java.util.Arrays.copyOfRange(hours.get(0), 1, 6), "By class of status: 200, 404");
    assertArrayEquals(new long[]{2, 0, 1, 0, 1}, java.util.Arrays.copyOfRange(hours.get(3), 1, 6), "By class of status: 500, 301");
  }

  @Test
  void keepsTheRowsOfAFile() throws Exception {
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(REQUESTS), stats, Long.MAX_VALUE);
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
    assertEquals(List.of(Map.entry(RequestLine.Format.EXTENDED_NCSA, 2L)), stats.formats(), "Counted whatever the filter");
    assertEquals(1, stats.matched());
    assertEquals(List.of(Map.entry("192.0.2.2", 1L)), stats.addresses.top(10));
    assertEquals(1, stats.rows().size());
  }

  @Test
  void countsThePathsAndTheirDirectories() throws Exception {
    String text = String.join("\n",
        line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /wp-admin/install.php?step=1 HTTP/1.1", 404, "-"),
        line("192.0.2.1", "09/Dec/2026:00:11:00 +0000", "POST /wp-admin/install.php HTTP/1.1", 404, "-"),
        line("192.0.2.1", "09/Dec/2026:00:12:00 +0000", "GET /wp-admin/ HTTP/1.1", 404, "-"),
        line("192.0.2.1", "09/Dec/2026:00:13:00 +0000", "GET /index.html HTTP/1.1", 200, "-"),
        line("192.0.2.1", "09/Dec/2026:00:14:00 +0000", "GET /?q=1 HTTP/1.1", 200, "-"),
        line("192.0.2.1", "09/Dec/2026:00:15:00 +0000", "OPTIONS * HTTP/1.1", 200, "-"),
        line("192.0.2.1", "09/Dec/2026:00:16:00 +0000", "GET /" + "x".repeat(600) + " HTTP/1.1", 404, "-"),
        "") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    List<Map.Entry<String, Long>> paths = stats.paths.top(10);
    assertEquals(Map.entry("/wp-admin/install.php", 2L), paths.get(0), "Without the query");
    assertTrue(paths.contains(Map.entry("/", 1L)));
    assertTrue(paths.contains(Map.entry("*", 1L)));
    assertTrue(paths.contains(Map.entry("/" + "x".repeat(RequestStats.PATH_LENGTH - 1) + "…", 1L)), "Cut at its limit");
    assertEquals(List.of(Map.entry("/", 3L), Map.entry("/wp-admin/", 3L)), stats.directories.top(10),
        "The paths at the root under '/', a long path too");
    assertEquals(1, stats.notPath());
  }

  @Test
  void countsTheReferersAndTheirHosts() throws Exception {
    String text = String.join("\n",
        referred("https://www.google.com/"),
        referred("https://www.google.com/search?q=x"),
        referred("http://WWW.GOOGLE.COM:80/"),
        referred("-"),
        referred("android-app://com.example.app/"),
        referred("not a url"),
        referred(""),
        referred("https://example.org/" + "x".repeat(600)),
        // NCSA: no referrer, not counted
        "192.0.2.1 - - [09/Dec/2026:00:10:00 +0000] \"GET / HTTP/1.1\" 200 1",
        "") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(9, stats.matched());
    assertEquals(8, stats.referers.total(), "Only the lines in the extended format");
    assertTrue(stats.referers.top(10).contains(Map.entry("-", 1L)));
    assertTrue(stats.referers.top(10).contains(Map.entry("https://example.org/" + "x".repeat(RequestStats.REFERER_COUNT_LENGTH - 20) + "…", 1L)),
        "Cut at its limit");
    assertEquals(List.of(Map.entry("www.google.com", 3L), Map.entry("-", 1L), Map.entry("com.example.app", 1L), Map.entry("example.org", 1L)),
        stats.refererHosts.top(10), "By host in lower case, without the port");
    assertEquals(1, stats.notUrl(), "Not empty, not a URL");
    assertEquals(1, stats.emptyReferer(), "Empty, not none");
  }

  @Test
  void countsOnlyTheReferersThatMatch() throws Exception {
    String text = referred("https://www.google.com/") + "\n" + referred("https://www.google.com/search?q=x") + "\n" + referred("-") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.builder().refererHost("www.google.com").build(), 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(2, stats.matched());
    assertEquals(List.of(Map.entry("www.google.com", 2L)), stats.refererHosts.top(10));
  }

  @Test
  void countsOnlyThePathsThatMatch() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /wp-admin/a.php HTTP/1.1", 404, "-") + "\n"
        + line("192.0.2.1", "09/Dec/2026:00:11:00 +0000", "GET /wp-admin/b.php?x HTTP/1.1", 404, "-") + "\n"
        + line("192.0.2.1", "09/Dec/2026:00:12:00 +0000", "GET /index.html HTTP/1.1", 200, "-") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.of(null, null, null, null, "/wp-admin/*"), 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(2, stats.matched());
    assertEquals(List.of(Map.entry("/wp-admin/a.php", 1L), Map.entry("/wp-admin/b.php", 1L)), stats.paths.top(10));
    assertEquals("/wp-admin/b.php?x", stats.rows().get(1).target, "The rows keep the query");
  }

  @Test
  void countsTheMethods() throws Exception {
    String text = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "-") + "\n"
        + line("192.0.2.1", "09/Dec/2026:00:11:00 +0000", "GET /b HTTP/1.1", 200, "-") + "\n"
        + line("192.0.2.1", "09/Dec/2026:00:12:00 +0000", "post /c HTTP/1.1", 200, "-") + "\n"
        + line("192.0.2.1", "09/Dec/2026:00:13:00 +0000", "\\x16\\x03", 400, "-") + "\n";
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    text(write(text), stats, Long.MAX_VALUE);
    assertEquals(List.of(Map.entry("GET", 2L), Map.entry("-", 1L), Map.entry("post", 1L)), stats.methods.top(10),
        "As logged; '-' without a method");
    RequestStats posts = new RequestStats(RequestFilter.of(null, null, null, null, null, "POST"), 1000, 1_000_000);
    text(write(text), posts, Long.MAX_VALUE);
    assertEquals(1, posts.matched());
  }

  @ParameterizedTest
  @CsvSource(value = {"/a/b/c, /a/", "/a/, /a/", "/a, /", "/, /", "//x, //", "'', ", "*, ", "http://example.org/, "})
  void groupsAPathByItsFirstSegment(String path, String directory) {
    assertEquals(directory, RequestStats.directory(path));
  }

  @Test
  void namesTheInternalAddressOfMostRequestsAsAProxy() {
    RequestStats.Counts proxied = new RequestStats.Counts();
    for (int i = 0; i < 3; i++) proxied.add("127.0.0.1");
    proxied.add("203.0.113.7");
    assertEquals("127.0.0.1", GetRequestLog.proxy(proxied));
    proxied.add("203.0.113.8");
    proxied.add("203.0.113.9");
    assertNull(GetRequestLog.proxy(proxied), "Half of the requests, not more");
    RequestStats.Counts direct = new RequestStats.Counts();
    for (int i = 0; i < 3; i++) direct.add("203.0.113.7");
    assertNull(GetRequestLog.proxy(direct), "A public address");
    RequestStats.Counts named = new RequestStats.Counts();
    named.add("localhost");
    assertNull(GetRequestLog.proxy(named), "Names are not resolved");
    assertNull(GetRequestLog.proxy(new RequestStats.Counts()));
  }

  @Test
  void marksTheAddressOfTheAdministratorInAFileOfToday() throws Exception {
    ZoneId zone = ZoneId.of("Australia/Sydney");
    String now = DateTimeFormatter.ofPattern("dd/MMM/yyyy:HH:mm:ss Z", Locale.ENGLISH).format(OffsetDateTime.now(zone));
    RequestStats today = new RequestStats(RequestFilter.NONE, 1000, 1_000_000, zone, null);
    text(write(line("203.0.113.7", now, "GET / HTTP/1.1", 200, "-") + "\n"), today, Long.MAX_VALUE);
    assertEquals(IpAddress.parse("203.0.113.7"), GetRequestLog.self("203.0.113.7", null, today));
    assertEquals(IpAddress.parse("192.168.1.9"), GetRequestLog.self("192.168.1.9", Boolean.TRUE, today), "Forwarded and applied");
    assertNull(GetRequestLog.self("10.0.0.2", Boolean.FALSE, today), "The address of a proxy, not of the administrator");
    assertNull(GetRequestLog.self("localhost", null, today), "Not an address");
    RequestStats older = new RequestStats(RequestFilter.NONE, 1000, 1_000_000, zone, null);
    text(write(line("203.0.113.7", "09/Dec/2026:00:10:00 +0000", "GET / HTTP/1.1", 200, "-") + "\n"), older, Long.MAX_VALUE);
    assertNull(GetRequestLog.self("203.0.113.7", null, older), "Not a file of today");
    assertNull(GetRequestLog.self("203.0.113.7", null, new RequestStats(RequestFilter.NONE, 1000, 1_000_000, zone, null)), "No request");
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
  void showsTheDayOfTheFileInTheZoneOfTheServer() throws Exception {
    // Three days, one request an hour, logged in UTC as Jetty does by default
    StringBuilder text = new StringBuilder();
    for (int day = 7; day <= 9; day++) {
      for (int hour = 0; hour < 24; hour++) {
        text.append(line("192.0.2.1", String.format("%02d/Dec/2026:%02d:30:00 +0000", day, hour), "GET / HTTP/1.1", 200, "a")).append('\n');
      }
    }
    ZoneId sydney = ZoneId.of("Australia/Sydney");
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000, sydney, LocalDate.of(2026, 12, 8));
    text(write(text.toString()), stats, Long.MAX_VALUE);
    assertEquals(LocalDate.of(2026, 12, 8), stats.hoursDay());
    List<long[]> hours = stats.hours();
    assertEquals(RequestStats.MAX_HOURS, hours.size());
    assertEquals(LocalDateTime.of(2026, 12, 8, 0, 0), RequestStats.localTime(hours.get(0)[0]), "From local midnight");
    assertTrue(hours.stream().allMatch(h -> h[1] == 1));
    assertEquals(48, stats.hoursOutside(), "Before and after the day");

    // A day without requests: the day of the last request, in the zone
    RequestStats other = new RequestStats(RequestFilter.NONE, 1000, 1_000_000, sydney, LocalDate.of(2026, 11, 30));
    text(write(text.toString()), other, Long.MAX_VALUE);
    assertEquals(LocalDate.of(2026, 12, 10), other.hoursDay(), "09 Dec 23:30 UTC is 10 Dec in Sydney");
    assertEquals(11, other.hours().stream().mapToLong(h -> h[1]).sum());
  }

  @Test
  void countsTheHoursOfDaysWhenClocksChange() throws Exception {
    ZoneId sydney = ZoneId.of("Australia/Sydney");
    // 4 October 2026: 02:00 to 03:00; 5 April 2026: 03:00 back to 02:00
    for (LocalDate day : List.of(LocalDate.of(2026, 10, 4), LocalDate.of(2026, 4, 5))) {
      StringBuilder text = new StringBuilder();
      Instant start = day.atStartOfDay(sydney).toInstant();
      Instant end = day.plusDays(1).atStartOfDay(sydney).toInstant();
      for (Instant t = start.plusSeconds(1800); t.isBefore(end); t = t.plusSeconds(3600)) {
        OffsetDateTime utc = t.atOffset(ZoneOffset.UTC);
        text.append(line("192.0.2.1", NCSA.format(utc), "GET / HTTP/1.1", 200, "a")).append('\n');
      }
      RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000, sydney, day);
      text(write(text.toString()), stats, Long.MAX_VALUE);
      List<Long> counts = stats.hours().stream().map(h -> h[1]).collect(java.util.stream.Collectors.toList());
      assertEquals(RequestStats.MAX_HOURS, counts.size());
      assertEquals(day.getMonthValue() == 10 ? 0L : 2L, counts.get(2), "The hour skipped or repeated");
      assertEquals(0, stats.hoursOutside());
    }
  }

  @Test
  void writesTimesInTheZoneOfTheServer() {
    ZoneId sydney = ZoneId.of("Australia/Sydney");
    assertEquals("2026-12-10T10:30:00+11:00", GetRequestLog.time(OffsetDateTime.parse("2026-12-09T23:30:00Z"), sydney));
    assertEquals("2026-07-10T09:30:00+10:00", GetRequestLog.time(OffsetDateTime.parse("2026-07-10T01:30:00+02:00"), sydney));
    assertEquals("2026-12-09T23:30:00Z", GetRequestLog.time(OffsetDateTime.parse("2026-12-10T10:30:00+11:00"), ZoneOffset.UTC));
  }

  @Test
  void readsTheDateInTheNameOfAFile() {
    assertEquals(LocalDate.of(2026, 12, 9), GetRequestLog.dateInName("2026_12_09.request.log"));
    assertEquals(LocalDate.of(2026, 12, 9), GetRequestLog.dateInName("access.2026-12-09.log.gz"));
    assertNull(GetRequestLog.dateInName("request.log"));
    assertNull(GetRequestLog.dateInName("access.2026-12.log"), "A month is not a day");
    assertNull(GetRequestLog.dateInName("2026-02-31.log"));
    assertNull(GetRequestLog.dateInName("12026-12-09.log"));
  }

  private static final DateTimeFormatter NCSA = DateTimeFormatter.ofPattern("dd/MMM/yyyy:HH:mm:ss Z", Locale.ENGLISH);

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
  void doesNotCountALineCutByAStop() throws Exception {
    String first = line("192.0.2.1", "09/Dec/2026:00:10:00 +0000", "GET /a HTTP/1.1", 200, "a") + "\n";
    String second = line("192.0.2.2", "09/Dec/2026:00:10:00 +0000", "GET /b HTTP/1.1", 200, "a");
    Path file = dir.resolve("cut.log.gz");
    Files.write(file, gzip(first + second));
    // The limit cuts the second line in its bytes field: "1234" would be read as "12"
    int limit = first.length() + second.indexOf(" 1234 ") + 3;
    RequestStats stats = new RequestStats(RequestFilter.NONE, 1000, 1_000_000);
    RequestScan scan;
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      scan = RequestScan.compressed(channel, stats, LINE_LENGTH, limit, 1_000_000);
    }
    assertEquals(Stop.OUTPUT_LIMIT, scan.stopped);
    assertEquals(1, stats.recognized());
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

  private static String referred(String referer) {
    return "192.0.2.1 - - [09/Dec/2026:00:10:00 +0000] \"GET / HTTP/1.1\" 200 1 \"" + referer + "\" \"curl/8.0\"";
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
