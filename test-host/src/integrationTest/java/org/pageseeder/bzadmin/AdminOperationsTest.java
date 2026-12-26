package org.pageseeder.bzadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.pageseeder.bzadmin.PackagedHostTest.parse;
import static org.pageseeder.bzadmin.PackagedHostTest.xpath;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;

import org.jspecify.annotations.Nullable;

/**
 * The admin operations against disposable fixtures (I3.2): log files in a directory of the test
 * task, the caches of the test host, generator statistics and system properties.
 */
final class AdminOperationsTest {

  private static @Nullable BerliozHost host;

  private static Path logs;

  private static Path outside;

  @BeforeAll
  static void start() throws Exception {
    host = BerliozHost.start("/");
    logs = Paths.get(System.getProperty("bzadmin.test.logs"));
    outside = Files.createDirectories(logs.resolveSibling(logs.getFileName() + "-outside"));
    Files.writeString(outside.resolve("secret.log"), "fixture-secret-outside-log\n");
    Files.writeString(logs.resolve("short.log"), "one INFO\ntwo WARN\r\nthree\n");
    Files.writeString(logs.resolve("notes.txt"), "fixture-secret-not-a-log\n");
    Files.writeString(logs.resolve("long.log"), "x".repeat(100_000) + "\nend\n");
    List<String> lines = new ArrayList<>();
    for (int i = 1; i <= 120_000; i++) lines.add("line " + i + " INFO " + "y".repeat(40));
    Files.write(logs.resolve("big.log"), lines);
    Files.createSymbolicLink(logs.resolve("link.log"), outside.resolve("secret.log"));
  }

  @AfterAll
  static void stop() throws Exception {
    if (host != null) host.close();
  }

  @Test
  void listsTheLogFiles() throws Exception {
    Document xml = parse(host.get("/bzadmin/logs.src").body());
    assertEquals("detected", xpath(xml, "//log-files/@origin"), "The file appender of logback");
    for (String name : new String[]{"fixture.log", "short.log", "big.log"}) {
      assertEquals(LogIds.fixture(name), xpath(xml, "//log-file[@name='" + name + "']/@id"), name);
    }
    for (String name : new String[]{"notes.txt", "link.log", "secret.log"}) {
      assertEquals("0", xpath(xml, "count(//log-file[@name='" + name + "'])"), name);
    }
    String html = host.get("/bzadmin/logs.html?view=files").body();
    assertTrue(html.contains("<option value=\"" + LogIds.fixture("short.log") + "\">short.log"), "The Files view selects files by ID");
  }

  @Test
  void readsALogFile() throws Exception {
    HttpResponse<String> response = raw("short.log", "");
    assertEquals(200, response.statusCode(), response.body());
    Document xml = parse(response.body());
    assertEquals("short.log", xpath(xml, "//log/@name"));
    assertEquals("3", xpath(xml, "count(//log/line)"));
    assertEquals("false", xpath(xml, "//log/@truncated"));
    assertEquals("1", xpath(xml, "//log/line[1]/@n"));
    assertEquals("WARN", xpath(xml, "//log/line[2]/@level"));
    assertEquals("two WARN", xpath(xml, "//log/line[2]"), "No carriage return");
    String id = LogIds.fixture("short.log");
    assertEquals(200, host.get("/bzadmin/logs/raw.html?id=" + id).statusCode());
    String json = host.get("/bzadmin/logs/raw.json?id=" + id).body();
    assertJson(json, "\"truncated\":false");
    assertJson(json, "\"lines\":[{\"position\":0,\"n\":1,\"level\":\"INFO\",\"text\":\"one INFO\"}");
  }

  /**
   * The lines added since a previous response, from its cursor; the end of the file again when the
   * file was replaced.
   */
  @Test
  void readsTheLinesAddedSinceACursor() throws Exception {
    Path follow = logs.resolve("follow.log");
    Files.writeString(follow, "one\ntwo");
    Document first = parse(raw("follow.log", "").body());
    assertEquals("true", xpath(first, "//log/line[2]/@incomplete"));
    String cursor = xpath(first, "//log/@cursor");
    Document none = parse(raw("follow.log", "&cursor=" + encode(cursor)).body());
    assertEquals("1", xpath(none, "count(//log/line)"), "The incomplete line again");
    Files.writeString(follow, " INFO\nthree\n", StandardOpenOption.APPEND);
    Document next = parse(raw("follow.log", "&cursor=" + encode(cursor)).body());
    assertEquals("false", xpath(next, "//log/@reset"));
    assertEquals("2", xpath(next, "count(//log/line)"));
    assertEquals("two INFO", xpath(next, "//log/line[1]"));
    assertEquals("three", xpath(next, "//log/line[2]"));
    assertEquals("2", xpath(next, "//log/line[1]/@n"));
    String html = host.get("/bzadmin/logs/raw.html?id=" + LogIds.fixture("follow.log") + "&cursor=" + encode(cursor)).body();
    assertTrue(html.contains("name=\"cursor\" value=\"" + xpath(next, "//log/@cursor") + "\""), "The page has the next cursor");
    // Rotated
    Files.move(follow, logs.resolve("follow.log.1"), StandardCopyOption.REPLACE_EXISTING);
    Files.writeString(follow, "new\n");
    Document rotated = parse(raw("follow.log", "&cursor=" + encode(xpath(next, "//log/@cursor"))).body());
    assertEquals("true", xpath(rotated, "//log/@reset"));
    assertEquals("1", xpath(rotated, "count(//log/line)"));
    assertEquals("new", xpath(rotated, "//log/line[1]"));
    // Not a cursor: the end of the file
    Document invalid = parse(raw("follow.log", "&cursor=../../x").body());
    assertEquals("true", xpath(invalid, "//log/@reset"));
  }

  /**
   * A gzip archive: listed, decompressed from its start, without new lines to follow, and the lines
   * before as for a text file.
   */
  @Test
  void readsACompressedLogFile() throws Exception {
    gzip(logs.resolve("archive.2026-12-01.0.log.gz"), "one INFO\ntwo WARN\nthree\n", 1);
    Files.write(logs.resolve("data.gz"), new byte[]{0x1F, (byte) 0x8B});
    Document list = parse(host.get("/bzadmin/logs.src").body());
    assertEquals("true", xpath(list, "//log-file[@name='archive.2026-12-01.0.log.gz']/@compressed"));
    assertEquals("", xpath(list, "//log-file[@name='short.log']/@compressed"));
    assertEquals("0", xpath(list, "count(//log-file[@name='data.gz'])"), "Only *.log.gz archives");
    Document xml = parse(raw("archive.2026-12-01.0.log.gz", "&lines=2&cursor=" + encode("0123456789abcdef.0.1")).body());
    assertEquals("true", xpath(xml, "//log/@compressed"));
    assertEquals("false", xpath(xml, "//log/@reset"), "The cursor is ignored");
    assertEquals("", xpath(xml, "//log/@cursor"), "No new lines to follow");
    assertEquals("", xpath(xml, "//log/@stopped"));
    assertEquals("24", xpath(xml, "//log/@uncompressed-size"));
    assertEquals("24", xpath(xml, "//log/@read"));
    assertEquals("two WARN", xpath(xml, "//log/line[1]"));
    assertEquals("2", xpath(xml, "//log/line[1]/@n"));
    Document earlier = parse(raw("archive.2026-12-01.0.log.gz", "&before=" + encode(xpath(xml, "//log/@before"))).body());
    assertEquals("false", xpath(earlier, "//log/@reset"));
    assertEquals("one INFO", xpath(earlier, "//log/line[1]"));
    assertEquals("1", xpath(earlier, "count(//log/line)"));
    assertEquals("", xpath(earlier, "//log/@before"), "The first line of the archive");
    String id = LogIds.fixture("archive.2026-12-01.0.log.gz");
    String html = host.get("/bzadmin/logs/raw.html?id=" + id).body();
    assertFalse(html.contains("follow-log"), html);
    assertTrue(html.contains("A compressed archive, read from its start"), html);
    String json = host.get("/bzadmin/logs/raw.json?id=" + id).body();
    assertJson(json, "\"compressed\":true");
    assertJson(json, "\"uncompressedSize\":24");
    assertFalse(json.contains("\"cursor\""), json);
  }

  @Test
  void reportsWhyACompressedLogFileWasNotReadToItsEnd() throws Exception {
    Path whole = gzip(logs.resolve("cut.log.gz"), "line INFO\n", 10_000);
    byte[] bytes = Files.readAllBytes(whole);
    Files.write(whole, java.util.Arrays.copyOf(bytes, bytes.length / 2));
    Document cut = parse(raw("cut.log.gz", "").body());
    assertEquals("ends-early", xpath(cut, "//log/@stopped"));
    assertEquals("", xpath(cut, "//log/@uncompressed-size"));
    assertEquals("1000", xpath(cut, "count(//log/line)"), "The lines before the cut");
    Files.writeString(logs.resolve("text.log.gz"), "fixture text, not gzip\n");
    Document text = parse(raw("text.log.gz", "").body());
    assertEquals("invalid", xpath(text, "//log/@stopped"));
    assertEquals("0", xpath(text, "count(//log/line)"));
    // 200 MB of text in a small archive: decompressed up to the limit only
    gzip(logs.resolve("large.log.gz"), "line\n".repeat(200_000), 200);
    Document large = parse(raw("large.log.gz", "").body());
    assertEquals("output-limit", xpath(large, "//log/@stopped"));
    assertEquals(Long.toString(128L * 1024 * 1024), xpath(large, "//log/@read"));
    assertEquals("200000000", xpath(large, "//log/@reported-size"));
    assertEquals("1000", xpath(large, "count(//log/line)"));
  }

  /**
   * A log file analysed as a request log: counts and rows of the requests that match the filters,
   * in XML, JSON and HTML, and the expected failures.
   */
  @Test
  void analysesARequestLog() throws Exception {
    String lines = "2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started\n"
        + request("203.0.113.7", "00:10:00", "GET /a HTTP/1.1", 200, "Mozilla/5.0") + "\n"
        + request("203.0.113.8", "00:20:00", "GET /b?q=fixture HTTP/1.1", 404, "Googlebot/2.1") + "\n"
        + request("2001:db8::1", "01:05:00", "GET /a HTTP/1.1", 404, "Mozilla/5.0") + "\n"
        + "198.51.100.1 - alice [09/Dec/2026:02:00:00 +0000] \"POST /api HTTP/1.1\" 503 -\n";
    Files.writeString(logs.resolve("2026_12_09.request.log"), lines);
    String id = LogIds.fixture("2026_12_09.request.log");
    HttpResponse<String> response = host.get("/bzadmin/logs/requests.src?id=" + id);
    assertEquals(200, response.statusCode(), response.body());
    Document xml = parse(response.body());
    assertEquals("5", xpath(xml, "//request-log/@lines"));
    assertEquals("4", xpath(xml, "//request-log/@recognized"));
    assertEquals("1", xpath(xml, "//request-log/@unrecognized"));
    assertEquals("extended-ncsa", xpath(xml, "//formats/format[1]/@name"), "The most common first");
    assertEquals("3", xpath(xml, "//formats/format[1]/@count"));
    assertEquals("1", xpath(xml, "//formats/format[@name='ncsa']/@count"));
    assertEquals("false", xpath(xml, "//request-log/@partial"));
    // In the time zone of the server, the same instant as logged
    assertEquals(OffsetDateTime.parse("2026-12-09T00:10:00Z").toInstant(), OffsetDateTime.parse(xpath(xml, "//request-log/@first")).toInstant());
    assertEquals("2", xpath(xml, "//statuses/status[@code='404']/@count"));
    assertEquals("2", xpath(xml, "//ranges/range[@cidr='203.0.113.0/24']/@count"));
    assertEquals("1", xpath(xml, "//ranges/range[@cidr='2001:db8::/48']/@count"));
    assertEquals("2", xpath(xml, "//agents/agent[.='Mozilla/5.0']/@count"));
    assertEquals("Other browser", xpath(xml, "//agent-groups/agent-group[1]/@name"));
    assertEquals("2", xpath(xml, "//agent-groups/agent-group[1]/@count"));
    assertEquals("bot", xpath(xml, "//agent-groups/agent-group[@name='Googlebot']/@kind"));
    assertEquals("24", xpath(xml, "count(//hours/hour)"), "Every hour of the day");
    assertEquals(xpath(xml, "sum(//hours/hour/@count)"), xpath(xml, "sum(//hours/hour/@count-2xx) + sum(//hours/hour/@count-3xx) + sum(//hours/hour/@count-4xx) + sum(//hours/hour/@count-5xx)"), "By class of status");
    assertEquals("4", xpath(xml, "count(//rows/row)"));
    assertEquals("alice", xpath(xml, "//rows/row[4]/@user"));
    assertEquals("", xpath(xml, "//rows/row[4]/@bytes"), "No bytes");

    Document filtered = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&status=4xx&ip=203.0.113.0/24").body());
    assertEquals("1", xpath(filtered, "//request-log/@matched"));
    assertEquals("/b?q=fixture", xpath(filtered, "//rows/row/@target"));
    assertEquals("4xx", xpath(filtered, "//filter/@status"));
    Document limited = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&rows=2").body());
    assertEquals("2", xpath(limited, "count(//rows/row)"));
    assertEquals("4", xpath(limited, "//request-log/@matched"), "Every request is counted");

    String json = host.get("/bzadmin/logs/requests.json?id=" + id + "&agent=bot").body();
    assertJson(json, "\"matched\":1");
    assertJson(json, "\"agent\":\"bot\"");
    assertJson(json, "\"formats\":{\"values\":[{\"name\":\"extended-ncsa\",\"count\":3},{\"name\":\"ncsa\",\"count\":1}]}");
    Document grouped = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&agent-group=googlebot").body());
    assertEquals("1", xpath(grouped, "//request-log/@matched"));
    assertEquals("googlebot", xpath(grouped, "//filter/@agent-group"));
    // Paths without their query, and their directories
    assertEquals("2", xpath(xml, "//paths/path[.='/a']/@count"));
    assertEquals("1", xpath(xml, "//paths/path[.='/b']/@count"), "Without the query");
    assertEquals("4", xpath(xml, "//directories/directory[.='/']/@count"));
    assertEquals("0", xpath(xml, "//directories/@not-path"));
    Document byPath = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&path=/b").body());
    assertEquals("1", xpath(byPath, "//request-log/@matched"));
    assertEquals("/b", xpath(byPath, "//filter/@path"));
    assertEquals("3", xpath(parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&path=/a*").body()), "//request-log/@matched"), "/a twice and /api");
    assertJson(host.get("/bzadmin/logs/requests.json?id=" + id).body(), "\"notPath\":0");
    // Methods
    assertEquals("3", xpath(xml, "//methods/method[.='GET']/@count"));
    assertEquals("1", xpath(xml, "//methods/method[.='POST']/@count"));
    Document posts = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&method=post").body());
    assertEquals("1", xpath(posts, "//request-log/@matched"));
    assertEquals("POST", xpath(posts, "//filter/@method"));
    // Referrers, only on the lines in the extended format
    assertEquals("3", xpath(xml, "//referers/referer[.='-']/@count"));
    assertEquals("3", xpath(xml, "//referer-hosts/referer-host[@host='-']/@count"));
    assertEquals("0", xpath(xml, "//referer-hosts/@not-url"));
    Document direct = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&referer-host=-").body());
    assertEquals("3", xpath(direct, "//request-log/@matched"), "Not the line in the NCSA format, without a referrer");
    assertEquals("-", xpath(direct, "//filter/@referer-host"));
    assertEquals("0", xpath(parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&referer=https://*").body()), "//request-log/@matched"));
    assertJson(host.get("/bzadmin/logs/requests.json?id=" + id).body(), "\"notUrl\":0");
    // Hours, in the zone of the server, as the hours counted
    int hour = OffsetDateTime.parse("2026-12-09T00:10:00Z").atZoneSameInstant(java.time.ZoneId.systemDefault()).getHour();
    long inThatHour = java.util.stream.Stream.of("00:10", "00:20", "01:05", "02:00")
        .filter(t -> OffsetDateTime.parse("2026-12-09T" + t + ":00Z").atZoneSameInstant(java.time.ZoneId.systemDefault()).getHour() == hour).count();
    Document inHour = parse(host.get("/bzadmin/logs/requests.src?id=" + id + "&hour=" + hour).body());
    assertEquals(Long.toString(inThatHour), xpath(inHour, "//request-log/@matched"), "The requests in that hour of the server's zone");
    assertEquals(Integer.toString(hour), xpath(inHour, "//filter/@hour"));
    assertEquals(400, host.get("/bzadmin/logs/requests.src?id=" + id + "&hour=24").statusCode());
    HttpResponse<String> badMethod = host.get("/bzadmin/logs/requests.src?id=" + id + "&method=G3T");
    assertEquals(400, badMethod.statusCode());
    assertEquals("method", xpath(parse(badMethod.body()), "//no-log[@reason='invalid-filter']/@parameter"));
    String html = host.get("/bzadmin/logs/requests.html?id=" + id).body();
    assertTrue(html.contains("<donut-chart values=\"1,0,2,1,0\""), html);
    assertTrue(html.contains("Analyse<span class=\"visually-hidden\"> requests</span>"), html);

    HttpResponse<String> invalid = host.get("/bzadmin/logs/requests.src?id=" + id + "&ip=localhost");
    assertEquals(400, invalid.statusCode());
    assertEquals("ip", xpath(parse(invalid.body()), "//no-log[@reason='invalid-filter']/@parameter"));
    HttpResponse<String> page = host.get("/bzadmin/logs/requests.html?id=" + id + "&status=4x");
    assertEquals(400, page.statusCode());
    assertTrue(page.body().contains("The status filter is not valid"), page.body());
    assertEquals(404, host.get("/bzadmin/logs/requests.src?id=0000000000000000").statusCode());
    assertEquals(404, host.get("/bzadmin/logs/requests.src?name=secret.log").statusCode(), "Outside the log directory");
    assertEquals("no-file", xpath(parse(host.get("/bzadmin/logs/requests.src").body()), "//no-log/@reason"));
    assertEquals(200, host.get("/bzadmin/logs/requests.json").statusCode());
    HttpResponse<String> none = host.get("/bzadmin/logs/requests.html");
    assertEquals(200, none.statusCode());
    assertTrue(none.body().contains("<option value=\"" + id + "\">"), "The selector, without an analysis");
  }

  @Test
  void analysesACompressedRequestLog() throws Exception {
    Path archive = gzip(logs.resolve("2026_12_08.request.log.gz"), request("203.0.113.7", "05:00:00", "GET / HTTP/1.1", 200, "curl/8") + "\n", 100);
    Document xml = parse(host.get("/bzadmin/logs/requests.src?id=" + LogIds.fixture(archive.getFileName().toString())).body());
    assertEquals("true", xpath(xml, "//request-log/@compressed"));
    assertEquals("100", xpath(xml, "//request-log/@matched"));
    assertEquals("", xpath(xml, "//request-log/@stopped"));
    assertEquals("100", xpath(xml, "//rows/row[last()]/@n"));
    assertEquals("134217728", xpath(xml, "//request-log/@limit"));
    assertJson(host.get("/bzadmin/logs/requests.json?id=" + LogIds.fixture(archive.getFileName().toString())).body(), "\"limitMax\":1073741824");
  }

  /**
   * The summary of a request log for trends (beta): buckets and active clients in XML and JSON, the
   * same summary again from memory, and the expected failures.
   */
  @Test
  void summarizesARequestLogForTrends() throws Exception {
    String lines = "2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started\n"
        + request("203.0.113.7", "00:10:00", "GET /a HTTP/1.1", 200, "Mozilla/5.0") + "\n"
        + request("203.0.113.7", "00:12:00", "GET /b HTTP/1.1", 404, "Mozilla/5.0") + "\n"
        + request("203.0.113.8", "00:20:00", "GET /b HTTP/1.1", 404, "Googlebot/2.1") + "\n"
        + request("2001:db8::1", "01:05:00", "GET /a HTTP/1.1", 503, "Mozilla/5.0") + "\n";
    Files.writeString(logs.resolve("2026_12_10.request.log"), lines);
    String id = LogIds.fixture("2026_12_10.request.log");
    HttpResponse<String> response = host.get("/bzadmin/logs/trends/file.src?id=" + id);
    assertEquals(200, response.statusCode(), response.body());
    Document xml = parse(response.body());
    assertEquals("5", xpath(xml, "//request-trend/@lines"));
    assertEquals("4", xpath(xml, "//request-trend/@recognized"));
    assertEquals("true", xpath(xml, "//request-trend/@complete"));
    assertEquals("300", xpath(xml, "//request-trend/@step"));
    assertEquals(java.time.ZoneId.systemDefault().getId(), xpath(xml, "//request-trend/@zone"));
    assertEquals("3", xpath(xml, "count(//buckets/bucket)"), "00:10, 00:20 and 01:05");
    assertEquals("2", xpath(xml, "//buckets/bucket[1]/@count"));
    assertEquals("1", xpath(xml, "//buckets/bucket[2]/@robots"));
    assertEquals("1", xpath(xml, "//buckets/bucket[3]/@count-5xx"));
    assertEquals(OffsetDateTime.parse("2026-12-09T00:10:00Z").toInstant(), OffsetDateTime.parse(xpath(xml, "//buckets/bucket[1]/@start")).toInstant());
    assertEquals("10", xpath(xml, "//clients/@precision"));
    assertEquals("2", xpath(xml, "sum(//clients/hour/@estimate)"), "Not the robot");
    assertFalse(response.body().contains("203.0.113.7"), "No client data");
    // From memory: the same summary
    Document again = parse(host.get("/bzadmin/logs/trends/file.src?id=" + id).body());
    assertEquals(xpath(xml, "string(//clients/hour[1])"), xpath(again, "string(//clients/hour[1])"));
    assertEquals(xpath(xml, "//request-trend/@read"), xpath(again, "//request-trend/@read"));
    String json = host.get("/bzadmin/logs/trends/file.json?id=" + id).body();
    assertJson(json, "\"noTime\":0");
    assertJson(json, "\"count4xx\":1");
    // The Trends view: the days of the daily request log, the summary of the day selected
    String log = logs.getFileName() + "/*.request.log";
    String query = "?log=" + java.net.URLEncoder.encode(log, java.nio.charset.StandardCharsets.UTF_8) + "&day=2026-12-10&day=2026-11-01";
    Document trends = parse(host.get("/bzadmin/logs/trends.src" + query).body());
    assertEquals(log, xpath(trends, "//request-trends/@log"));
    assertEquals("14", xpath(trends, "count(//request-trends/day)"), "The last 14 days");
    assertEquals(id, xpath(trends, "//request-trends/day[@date = '2026-12-10']/@id"));
    assertEquals(String.valueOf(lines.length()), xpath(trends, "//request-trends/day[@date = '2026-12-10']/@size"));
    assertEquals("true", xpath(trends, "//request-trends/day[@date = '2026-12-10']/@selected"));
    assertEquals("1", xpath(trends, "count(//request-trends/request-trend)"), "Not a day outside the period");
    assertEquals(id, xpath(trends, "//request-trends/request-trend/@id"));
    HttpResponse<String> page = host.get("/bzadmin/logs/trends.html" + query);
    assertEquals(200, page.statusCode(), page.body());
    assertTrue(page.body().contains("class=\"trend-chart trend-requests-total\""), page.body());
    assertTrue(page.body().contains("unit=\"clients\""), page.body());
    assertFalse(page.body().contains(xpath(xml, "string(//clients/hour[1])")), "No sketch in the page");

    assertEquals(404, host.get("/bzadmin/logs/trends/file.src?id=0000000000000000").statusCode());
    assertEquals("no-file", xpath(parse(host.get("/bzadmin/logs/trends/file.src").body()), "//no-log/@reason"));
    assertEquals(200, host.get("/bzadmin/logs/trends/file.json").statusCode());
  }

  /** The Files view stops after 16 MiB of compressed data, an analysis does not. */
  @Test
  void analysesALargeArchiveToItsEnd() throws Exception {
    Path archive = logs.resolve("large.request.log.gz");
    java.util.Random random = new java.util.Random(1);
    // Base64 of random bytes: gzip only makes it a quarter smaller
    byte[] bytes = new byte[3 * 1024 * 1024];
    try (GZIPOutputStream gzip = new GZIPOutputStream(Files.newOutputStream(archive), 64 * 1024)) {
      for (int i = 0; i < 6; i++) {
        random.nextBytes(bytes);
        gzip.write(java.util.Base64.getMimeEncoder(1000, new byte[]{'\n'}).encode(bytes));
      }
      gzip.write(("\n" + request("203.0.113.7", "05:00:00", "GET / HTTP/1.1", 200, "curl/8")).getBytes(StandardCharsets.UTF_8));
    }
    try {
      assertTrue(Files.size(archive) > 16 * 1024 * 1024, "Over the limit of the Files view");
      String id = LogIds.fixture(archive.getFileName().toString());
      Document xml = parse(host.get("/bzadmin/logs/requests.src?id=" + id).body());
      assertEquals("", xpath(xml, "//request-log/@stopped"));
      assertEquals("1", xpath(xml, "//request-log/@matched"), "The last line");
      Document raw = parse(host.get("/bzadmin/logs/raw.src?id=" + id).body());
      assertEquals("input-limit", xpath(raw, "//log/@stopped"));
    } finally {
      Files.deleteIfExists(archive);
    }
  }

  private static String request(String address, String time, String line, int status, String agent) {
    return address + " - - [09/Dec/2026:" + time + " +0000] \"" + line + "\" " + status + " 512 \"-\" \"" + agent + "\"";
  }

  /**
   * @return the file, the text repeated in a gzip archive.
   */
  private static Path gzip(Path file, String text, int times) throws Exception {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    try (GZIPOutputStream gzip = new GZIPOutputStream(Files.newOutputStream(file), 64 * 1024)) {
      for (int i = 0; i < times; i++) gzip.write(bytes);
    }
    return file;
  }

  /**
   * The lines before the first line of a previous response, from its {@code before} cursor.
   */
  @Test
  void readsTheLinesBefore() throws Exception {
    Files.writeString(logs.resolve("earlier.log"), "one\ntwo\nthree\nfour\n");
    Document last = parse(raw("earlier.log", "&lines=1").body());
    assertEquals("four", xpath(last, "//log/line[1]"));
    assertEquals("14", xpath(last, "//log/line[1]/@position"));
    String before = xpath(last, "//log/@before");
    Document earlier = parse(raw("earlier.log", "&lines=2&before=" + encode(before)).body());
    assertEquals("false", xpath(earlier, "//log/@reset"));
    assertEquals("2", xpath(earlier, "count(//log/line)"));
    assertEquals("two", xpath(earlier, "//log/line[1]"));
    assertEquals("2", xpath(earlier, "//log/line[1]/@n"));
    Document first = parse(raw("earlier.log", "&before=" + encode(xpath(earlier, "//log/@before"))).body());
    assertEquals("one", xpath(first, "//log/line[1]"));
    assertEquals("", xpath(first, "//log/@before"), "The first line of the file");
    // Not a cursor: the end of the file
    Document invalid = parse(raw("earlier.log", "&before=x").body());
    assertEquals("true", xpath(invalid, "//log/@reset"));
    assertEquals("4", xpath(invalid, "count(//log/line)"));
  }

  @Test
  void boundsTheLinesRead() throws Exception {
    Document xml = parse(raw("big.log", "&lines=2147483647").body());
    assertEquals("5000", xpath(xml, "count(//log/line)"));
    assertEquals("true", xpath(xml, "//log/@truncated"));
    assertEquals("", xpath(xml, "//log/line[1]/@n"), "Line numbers unknown: only the end of the file is read");
    assertTrue(xpath(xml, "//log/line[last()]").startsWith("line 120000 "));
    Document defaults = parse(raw("short.log", "&lines=0").body());
    assertEquals("1", xpath(defaults, "count(//log/line)"), "At least one line");
  }

  @Test
  void boundsTheLineLength() throws Exception {
    Document xml = parse(raw("long.log", "").body());
    assertEquals("8193", xpath(xml, "string-length(//log/line[1])"));
    assertEquals("end", xpath(xml, "//log/line[2]"));
  }

  /**
   * Reads of a large file at the same time: each is bounded, and at most a few run at once (the
   * others wait, or are refused with 503).
   */
  @Test
  void boundsConcurrentReads() throws Exception {
    ExecutorService executor = Executors.newFixedThreadPool(16);
    try {
      List<Future<HttpResponse<String>>> responses = new ArrayList<>();
      for (int i = 0; i < 16; i++) responses.add(executor.submit(() -> raw("big.log", "&lines=5000")));
      int ok = 0;
      for (Future<HttpResponse<String>> future : responses) {
        HttpResponse<String> response = future.get(60, TimeUnit.SECONDS);
        if (response.statusCode() == 503) {
          assertEquals("busy", xpath(parse(response.body()), "//no-log/@reason"));
          continue;
        }
        assertEquals(200, response.statusCode(), response.body());
        assertEquals("5000", xpath(parse(response.body()), "count(//log/line)"));
        ok++;
      }
      assertTrue(ok >= 4, ok + " reads");
    } finally {
      executor.shutdownNow();
    }
  }

  /**
   * Only the {@code .log} files listed in a log directory, by ID: no name or path from the request
   * reaches the file system.
   */
  @ParameterizedTest
  @ValueSource(strings = {"outside", "notes.txt", "link.log", "link-target", "missing.log", "../short.log", "/etc/hosts",
      "etc-hosts", "SHORT", "short.log"})
  void readsOnlyListedLogFiles(String name) throws Exception {
    String id;
    switch (name) {
      case "outside": id = LogIds.of(outside.toRealPath().resolve("secret.log")); break;
      case "link-target": id = LogIds.of(logs.resolve("link.log").toRealPath()); break;
      case "etc-hosts": id = LogIds.of(Paths.get("/etc/hosts")); break;
      case "SHORT": id = LogIds.fixture("short.log").toUpperCase(); break;
      case "notes.txt": case "link.log": case "missing.log": id = LogIds.fixture(name); break;
      default: id = name;
    }
    HttpResponse<String> response = host.get("/bzadmin/logs/raw.src?id=" + encode(id));
    assertEquals(404, response.statusCode(), name);
    assertFalse(response.body().contains("fixture-secret"), name);
    assertEquals(id, xpath(parse(response.body()), "//no-log/@id"));
    HttpResponse<String> html = host.get("/bzadmin/logs/raw.html?id=" + encode(id));
    assertEquals(404, html.statusCode(), name);
    assertFalse(html.body().contains("fixture-secret"), name);
    assertTrue(html.body().contains("No such log file"), name);
  }

  /**
   * By name, as typed in a URL: only compared with the names of the files found, never a path.
   */
  @Test
  void readsALogFileByName() throws Exception {
    for (String name : new String[]{"short.log", logs.getFileName() + "/short.log"}) {
      HttpResponse<String> response = host.get("/bzadmin/logs/raw.src?name=" + encode(name));
      assertEquals(200, response.statusCode(), name);
      Document xml = parse(response.body());
      assertEquals(LogIds.fixture("short.log"), xpath(xml, "//log/@id"), name);
      assertEquals("3", xpath(xml, "count(//log/line)"), name);
    }
    String html = host.get("/bzadmin/logs/raw.html?name=short.log").body();
    assertTrue(html.contains("href=\"/bzadmin/logs/raw.html?name=short.log\""), "A link by name");
  }

  @ParameterizedTest
  @ValueSource(strings = {"../test-logs-outside/secret.log", "secret.log", "notes.txt", "link.log", "missing.log",
      "./short.log", "/etc/hosts", "SHORT.LOG", "other/short.log", "short.log/", "%2e%2e%2fsecret.log"})
  void readsOnlyListedLogFilesByName(String name) throws Exception {
    String path = name.startsWith("../") ? "../" + logs.getFileName() + "-outside/secret.log" : name;
    HttpResponse<String> response = host.get("/bzadmin/logs/raw.src?name=" + encode(path));
    assertEquals(404, response.statusCode(), path);
    assertFalse(response.body().contains("fixture-secret"), path);
    assertEquals(path, xpath(parse(response.body()), "//no-log/@name"));
    HttpResponse<String> html = host.get("/bzadmin/logs/raw.html?name=" + encode(path));
    assertEquals(404, html.statusCode(), path);
    assertFalse(html.body().contains("fixture-secret"), path);
  }

  @Test
  void requiresALogIdOrName() throws Exception {
    assertEquals(400, host.get("/bzadmin/logs/raw.src").statusCode());
  }

  @Test
  void setsTheRecentEventsThreshold() throws Exception {
    try {
      HttpResponse<String> response = host.post("/bzadmin/api/logs/recent/threshold.src", "threshold=WARN");
      assertEquals(200, response.statusCode(), response.body());
      assertEquals("WARN", xpath(parse(response.body()), "//recent-logs-threshold/@level"));
      assertEquals(400, host.post("/bzadmin/api/logs/recent/threshold.src", "threshold=BOGUS").statusCode());
    } finally {
      host.post("/bzadmin/api/logs/recent/threshold.src", "threshold=INFO");
    }
  }

  /**
   * The hash of the Login view of the Config page: a valid PBKDF2 hash of the password posted,
   * spaces included, which neither the response nor the log contains.
   */
  @Test
  void makesAPasswordHash() throws Exception {
    String password = " fixture-secret-password é ";
    String form = "password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
    HttpResponse<String> response = host.post("/bzadmin/api/config/password/hash.xml", form);
    assertEquals(200, response.statusCode(), response.body());
    assertEquals("no-store", response.headers().firstValue("Cache-Control").orElse(""));
    Document xml = parse(response.body());
    assertEquals("600000", xpath(xml, "/password-hash/@iterations"));
    String hash = xpath(xml, "/password-hash/@hash");
    assertTrue(pbkdf2Matches(password, hash), hash);
    assertFalse(pbkdf2Matches(password.trim(), hash), "Spaces are part of the password");
    assertNotEquals(hash, xpath(parse(host.post("/bzadmin/api/config/password/hash.xml", form).body()), "/password-hash/@hash"), "A random salt");
    assertFalse(response.body().contains("fixture-secret"), response.body());
    assertJson(host.post("/bzadmin/api/config/password/hash.json", form).body(), "\"iterations\":600000,\"hash\":\"$pbkdf2-sha256$i=600000$");

    HttpResponse<String> empty = host.post("/bzadmin/api/config/password/hash.xml", "password=");
    assertEquals(400, empty.statusCode());
    assertEquals("missing", xpath(parse(empty.body()), "/no-password-hash/@problem"));
    String longest = "x".repeat(1025);
    assertEquals("too-long", xpath(parse(host.post("/bzadmin/api/config/password/hash.xml", "password=" + longest).body()), "/no-password-hash/@problem"));
    assertFalse(Files.readString(Paths.get(System.getProperty("bzadmin.test.logs"), "fixture.log")).contains("fixture-secret-password"), "Not logged");
  }

  private static boolean pbkdf2Matches(String password, String hash) throws Exception {
    String[] parts = hash.split("\\$");
    if (parts.length != 5 || !"pbkdf2-sha256".equals(parts[1]) || !parts[2].startsWith("i=")) return false;
    java.util.Base64.Decoder base64 = java.util.Base64.getDecoder();
    byte[] salt = base64.decode(parts[3]);
    javax.crypto.spec.PBEKeySpec spec = new javax.crypto.spec.PBEKeySpec(password.toCharArray(), salt, Integer.parseInt(parts[2].substring(2)), 256);
    byte[] computed = javax.crypto.SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
    return salt.length == 16 && java.security.MessageDigest.isEqual(computed, base64.decode(parts[4]));
  }

  /**
   * The recent events of the logback adapter: the audit of the threshold operation is captured
   * (logged once the response is sent, so it may take a moment).
   */
  @Test
  void capturesRecentEvents() throws Exception {
    assertEquals(200, host.post("/bzadmin/api/logs/recent/threshold.src", "threshold=INFO").statusCode());
    String audit = "count(//event[@logger='org.pageseeder.bzadmin.audit'][@level='INFO']"
        + "[contains(@message, 'POST /bzadmin/api/logs/recent/threshold.src user=operator status=200')])";
    Document xml = null;
    for (int attempt = 0; attempt < 20; attempt++) {
      xml = parse(host.get("/bzadmin/logs/recent.src").body());
      if (!"0".equals(xpath(xml, audit))) break;
      Thread.sleep(100);
    }
    assertNotEquals("0", xpath(xml, audit), "The audit of the operation");
    assertEquals("logback", xpath(xml, "//recent-logs/@backend"));
    assertFalse(xpath(xml, "//recent-logs/@version").isEmpty(), "The version of logback");
    assertEquals("INFO", xpath(xml, "//recent-logs/@threshold"));
    assertEquals("INFO", xpath(xml, "//recent-logs/@root-level"), "The level of logback-test.xml");
    assertEquals("256", xpath(xml, "//recent-logs/@capacity"));
    assertTrue(Long.parseLong(xpath(xml, "//recent-logs/@captured")) >= Long.parseLong(xpath(xml, "count(//event)")));
    assertJson(host.get("/bzadmin/logs/recent.json").body(), "\"backend\":\"logback\",\"version\":\"" + xpath(xml, "//recent-logs/@version") + "\",\"threshold\":\"INFO\"");
    assertJson(host.get("/bzadmin/logs.json").body(), "\"origin\":\"detected\"");
    String html = host.get("/bzadmin/logs/recent.html").body();
    assertTrue(html.contains("<label for=\"threshold-level\">Capture threshold</label>"), html);
    assertTrue(html.contains("<option value=\"INFO\" selected>INFO (default)</option>"), html);
  }

  @Test
  void redactsSensitiveSystemProperties() throws Exception {
    for (String format : new String[]{".src", ".json", ".html"}) {
      HttpResponse<String> response = host.get("/bzadmin/system" + format + "?view=properties");
      assertEquals(200, response.statusCode(), format);
      assertFalse(response.body().contains("fixture-secret"), format);
      assertTrue(response.body().contains("fixture.database.password"), format);
      assertTrue(response.body().contains("fixture.database.url"), format);
    }
    assertJson(host.get("/bzadmin/system.json?view=properties").body(),
        "\"name\":\"fixture.database.password\",\"value\":\"[REDACTED]\"");
    Document xml = parse(host.get("/bzadmin/system.src?view=properties").body());
    assertEquals("[REDACTED]", xpath(xml, "//property[@name='fixture.database.password']/@value"));
    assertEquals(System.getProperty("java.version"), xpath(xml, "//property[@name='java.version']/@value"));
    // By value: the password of the URL and of its parameter
    assertEquals("jdbc:postgresql://fixture:[REDACTED]@db/app?user=fixture&password=[REDACTED]",
        xpath(xml, "//property[@name='fixture.database.url']/@value"));
    assertEquals("https://[REDACTED]@example.org/org/repo.git", xpath(xml, "//property[@name='fixture.repository']/@value"));
    assertEquals("host=db password=[REDACTED] region=eu", xpath(xml, "//property[@name='fixture.options']/@value"));
    // Berlioz's generator, behind the guard delegate
    assertEquals("org.pageseeder.bzadmin.guard.berlioz.system.GetSystemProperties", xpath(xml, "//content[@name='sysproperties']/@generator"));
    // The program arguments of the test JVM, not its main class; paths are kept
    String command = System.getProperty("sun.java.command", "");
    String main = command.strip().split("\\s+", 2)[0];
    String expected = command.strip().equals(main) ? main : main + " [REDACTED]";
    assertEquals(expected, xpath(xml, "//property[@name='sun.java.command']/@value"));
    assertEquals(System.getProperty("java.io.tmpdir"), xpath(xml, "//property[@name='java.io.tmpdir']/@value"));
  }

  /**
   * Only a POST resets the statistics: GET requests ignore {@code reset=true}. The statistics are
   * those of the generators in the services, so of the guarded ones.
   */
  @Test
  void resetsStatisticsOnlyWithPost() throws Exception {
    String listLibraries = "//statistic[@generator='org.pageseeder.bzadmin.guard.berlioz.system.ListLibraries']";
    host.get("/bzadmin/application.src");
    host.get("/bzadmin/application.src?reset=true");
    host.get("/bzadmin/application/statistics.src?reset=true");
    assertEquals("1", xpath(parse(host.get("/bzadmin/application/statistics.src").body()), "count(" + listLibraries + ")"));
    HttpResponse<String> reset = host.post("/bzadmin/api/application/statistics/reset.src", "");
    assertEquals(200, reset.statusCode(), reset.body());
    assertEquals("0", xpath(parse(host.get("/bzadmin/application/statistics.src").body()), "count(" + listLibraries + ")"));
  }

  @Test
  void managesCacheEntries() throws Exception {
    String cache = AccessPolicyTest.CACHE;
    // The static caching filter of the host (FixtureStaticCache) records the files it serves
    assertEquals(200, host.get("/css/fixture.css").statusCode());
    Document entries = parse(host.get("/bzadmin/cache/entries.src?" + cache + "&limit=1000").body());
    String key = xpath(entries, "//entries/entry[contains(@key, 'fixture.css')][1]/@key");
    assertFalse(key.isEmpty(), "Cached stylesheet");
    assertEquals(200, host.get("/bzadmin/cache/info.src?" + cache).statusCode());
    assertEquals(200, host.get("/bzadmin/cache/entries.src?" + cache + "&offset=2147483647&limit=2147483647").statusCode());

    HttpResponse<String> removed = host.post("/bzadmin/api/cache/entries/remove.src", cache + "&key=" + encode(key));
    assertEquals(200, removed.statusCode(), removed.body());
    assertEquals("true", xpath(parse(removed.body()), "//remove-cache-entry/@removed"));

    assertEquals(200, host.get("/css/fixture.css").statusCode());
    assertEquals(200, host.post("/bzadmin/api/cache/clear.src", cache).statusCode());
    assertEquals("0", xpath(parse(host.get("/bzadmin/cache/entries.src?" + cache).body()), "count(//entries/entry)"));
    assertEquals(200, host.post("/bzadmin/api/cache/clear.src", "").statusCode());
    assertJson(host.post("/bzadmin/api/cache/clear.json", "").body(), "\"caches\":[{\"provider\":\"");
  }

  @Test
  void listsXsltFilesInJson() throws Exception {
    String json = host.get("/bzadmin/xslt.json").body();
    assertJson(json, "\"name\":\"bzadmin.xsl\",\"path\":\"xslt/html/bzadmin.xsl\",\"type\":\"file\",\"source\":\"classpath\"");
    assertJson(json, "\"type\":\"folder\",\"files\":[");
  }

  /**
   * Unknown caches have a defined response, not a 500.
   */
  @ParameterizedTest
  @ValueSource(strings = {"/bzadmin/cache/info.src", "/bzadmin/cache/entries.src"})
  void readsUnknownCache(String path) throws Exception {
    assertEquals(404, host.get(path + "?provider=ehcache2&manager=__DEFAULT__&cache=no-such-cache").statusCode(), path);
    assertEquals(404, host.get(path + "?provider=ehcache2&manager=no-such-manager&cache=PSML").statusCode(), path);
    assertEquals(404, host.get(path + "?provider=no-such-provider&manager=__DEFAULT__&cache=PSML").statusCode(), path);
    assertEquals(400, host.get(path + "?cache=PSML").statusCode(), path);
  }

  @Test
  void changesUnknownCache() throws Exception {
    String unknown = "provider=ehcache2&manager=__DEFAULT__&cache=no-such-cache";
    assertEquals(404, host.post("/bzadmin/api/cache/entries/remove.src", unknown + "&key=x").statusCode());
    assertEquals(404, host.post("/bzadmin/api/cache/clear.src", unknown).statusCode());
    assertEquals(400, host.post("/bzadmin/api/cache/clear.src", "cache=no-such-cache").statusCode());
    HttpResponse<String> json = host.post("/bzadmin/api/cache/clear.json", unknown);
    assertEquals(404, json.statusCode());
    assertJson(json.body(), "\"problem\":\"unknown-cache\"");
  }

  /**
   * Operations that change state are POST only: Berlioz finds no GET service (404, not 405).
   */
  @ParameterizedTest
  @ValueSource(strings = {
      "/bzadmin/api/cache/clear", "/bzadmin/api/cache/entries/remove?key=x", "/bzadmin/api/cache/statistics?enable=true",
      "/bzadmin/api/cache/statistics/reset",
      "/bzadmin/api/logs/recent/threshold?threshold=WARN", "/bzadmin/api/application/statistics/reset",
      "/bzadmin/api/reload", "/bzadmin/api/config/reload", "/bzadmin/api/services/reload", "/bzadmin/api/xslt/cache/clear",
      "/bzadmin/api/redirects/reload", "/bzadmin/api/etags/reset",
      "/bzadmin/api/config/password/hash?password=x"})
  void rejectsGetForOperations(String path) throws Exception {
    int query = path.indexOf('?');
    String target = query < 0 ? path + ".src" : path.substring(0, query) + ".src" + path.substring(query);
    assertEquals(404, host.get(target).statusCode(), target);
  }

  /**
   * The routes that the pages did not use, and the paths of the internal API before it moved to
   * {@code /bzadmin/api/}, are gone: the pages keep their URLs and formats.
   */
  @ParameterizedTest
  @ValueSource(strings = {
      "/bzadmin/system/summary", "/bzadmin/system/runtime", "/bzadmin/system/cpu", "/bzadmin/system/properties",
      "/bzadmin/application/summary", "/bzadmin/service/match?url=/bzadmin/config.html",
      "/bzadmin/system/cpu/sample", "/bzadmin/system/runtime/sample",
      "/bzadmin/cache/info/sample?" + AccessPolicyTest.CACHE})
  void hasNoRemovedRoute(String path) throws Exception {
    int query = path.indexOf('?');
    for (String format : new String[]{".src", ".json"}) {
      String target = query < 0 ? path + format : path.substring(0, query) + format + path.substring(query);
      assertEquals(404, host.get(target).statusCode(), target);
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "/bzadmin/cache/clear", "/bzadmin/cache/entries/remove", "/bzadmin/cache/statistics",
      "/bzadmin/cache/statistics/reset", "/bzadmin/logs/recent/threshold", "/bzadmin/application/statistics/reset",
      "/bzadmin/config/reload", "/bzadmin/services/reload", "/bzadmin/xslt/cache/clear", "/bzadmin/config/password/hash"})
  void hasNoOperationOutsideTheApi(String path) throws Exception {
    assertEquals(404, host.post(path + ".src", "").statusCode(), path);
  }

  private static HttpResponse<String> raw(String name, String query) throws Exception {
    return host.get("/bzadmin/logs/raw.src?id=" + LogIds.fixture(name) + query);
  }

  /**
   * Asserts that the JSON, without whitespace between tokens, contains the fragment.
   */
  private static void assertJson(String json, String fragment) {
    String compact = json.replaceAll("\\s*([{}\\[\\],:])\\s*", "$1");
    assertTrue(compact.contains(fragment), () -> fragment + " in " + (compact.length() > 2000 ? compact.substring(0, 2000) + "…" : compact));
  }

  private static String encode(String value) {
    return URLEncoder.encode(value, StandardCharsets.UTF_8);
  }

}
