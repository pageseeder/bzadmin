package org.pageseeder.bzadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;

import javax.xml.transform.stream.StreamSource;

import org.junit.jupiter.api.Test;

/**
 * The Logs page renders the output of {@code ListLogFiles}, {@code GetLogEntries},
 * {@code GetRequestLog} and {@code GetRecentEvents}: the Recent, Files and Requests views, files
 * selected by ID, the cursor for new lines, the counts and rows of a request log with its filters,
 * the recent events, their logging framework and capture threshold, and expected failures.
 */
final class LogsXsltTest {

  private static final String FILES = "<log-files origin='detected'><log-directory name='logs' path='/var/log' total='1' truncated='false'>"
      + "<log-file id='0123456789abcdef' name='app.log' size='2048' datetime='2026-10-23T01:02:03Z'/>"
      + "</log-directory></log-files>";

  private static final String RECENT = "<recent-logs backend='logback' version='1.5.37' threshold='INFO' root-level='INFO' capacity='256' captured='0'/>";

  @Test
  void selectsLogFilesById() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok", FILES);
    assertTrue(html.contains("<form id=\"switch-logs\" action=\"/ctx/bzadmin/logs/raw.html\">"), html);
    assertTrue(html.contains("<select id=\"switch-logs-file\" class=\"input-group-field\" name=\"id\">"), "Opens the file without script");
    assertTrue(html.contains("<button type=\"submit\" class=\"button\">Show<span class=\"visually-hidden\"> log file</span></button>"), "Names what it shows: " + html);
    assertTrue(html.contains("<option value=\"0123456789abcdef\">app.log (2 KB)</option>"), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/raw.html?id=0123456789abcdef\" class=\"log-file-link\" data-id=\"0123456789abcdef\">app.log</a>"), html);
    assertTrue(html.contains("<td title=\"/var/log\">logs</td>"), html);
    assertTrue(html.contains("<td data-sort=\"2048\">2 KB</td>"), html);
    assertTrue(html.contains("The directories of the file appenders of the logging framework."), html);
  }

  @Test
  void groupsTheLogFilesByTheDateInTheirNames() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected'><log-directory name='logs' path='/var/log' total='8' truncated='false'>"
        + file("a1", "app-2026-10-31.log") + file("a2", "error.log") + file("a3", "app.2026-11-05.log")
        + file("a4", "app_2026_11_06.0.log") + file("a5", "app.log") + file("a6", "build-202611.log")
        + file("a7", "audit-2025-03.log") + file("a8", "audit-2025-12.log")
        + "</log-directory></log-files>");
    String select = html.substring(html.indexOf("<select id=\"switch-logs-file\""), html.indexOf("</select>"));
    assertEquals("<optgroup label=\"Current\">"
        + option("a5", "app.log") + option("a6", "build-202611.log") + option("a2", "error.log") + "</optgroup>"
        + "<optgroup label=\"2026-11\">" + option("a4", "app_2026_11_06.0.log") + option("a3", "app.2026-11-05.log") + "</optgroup>"
        + "<optgroup label=\"2026-10\">" + option("a1", "app-2026-10-31.log") + "</optgroup>"
        + "<optgroup label=\"2025\">" + option("a8", "audit-2025-12.log") + option("a7", "audit-2025-03.log") + "</optgroup>",
        select.substring(select.indexOf('>') + 1).replaceAll(">\\s+<", "><"), "Undated first, then newest to oldest");
  }

  @Test
  void namesTheDirectoryOfLogFilesFromSeveralPlaces() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='configured'>"
        + "<log-directory name='app' path='/var/log/app' total='1' truncated='false'>" + file("b1", "app.log") + "</log-directory>"
        + "<log-directory name='web' path='/var/log/web' total='1' truncated='false'>" + file("b2", "app.log") + "</log-directory>"
        + file("b3", "server.out") + "</log-files>");
    assertTrue(html.contains(option("b1", "app/app.log")), html);
    assertTrue(html.contains(option("b2", "web/app.log")), html);
    assertTrue(html.contains(option("b3", "server.out")), "A registered file has no directory: " + html);
    assertFalse(html.contains("<optgroup"), "Not grouped without dated files: " + html);
  }

  @Test
  void groupsCompressedLogFiles() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected'><log-directory name='logs' path='/var/log' total='4' truncated='false'>"
        + archive("c1", "app.1.log.gz") + file("c2", "app.log") + archive("c3", "app.2026-12-01.0.log.gz")
        + file("c4", "app.2026-12-02.log")
        + "</log-directory></log-files>");
    String select = html.substring(html.indexOf("<select id=\"switch-logs-file\""), html.indexOf("</select>"));
    assertEquals("<optgroup label=\"Current\">" + option("c2", "app.log") + "</optgroup>"
        + "<optgroup label=\"2026-12\">" + option("c4", "app.2026-12-02.log") + compressed("c3", "app.2026-12-01.0.log.gz") + "</optgroup>"
        + "<optgroup label=\"Undated archives\">" + compressed("c1", "app.1.log.gz") + "</optgroup>",
        select.substring(select.indexOf('>') + 1).replaceAll(">\\s+<", "><"), "Archives by date, undated ones last");
    assertTrue(html.contains("<td data-sort=\"2048\">2 KB (compressed)</td>"), html);
    assertTrue(html.contains("<dt>Total size</dt><dd class=\"key-metric-value\">8.2 KB</dd><dd class=\"key-metric-detail\">Of the files listed, on disk</dd>"), html);
    // Only undated files, one of them an archive: grouped, so that the archive is not selected by default
    String undated = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected'><log-directory name='logs' path='/var/log' total='2' truncated='false'>"
        + archive("d1", "app.1.log.gz") + file("d2", "app.log") + "</log-directory></log-files>");
    assertTrue(undated.contains("<optgroup label=\"Current\">"), undated);
    assertTrue(undated.indexOf(option("d2", "app.log")) < undated.indexOf(compressed("d1", "app.1.log.gz")), undated);
  }

  @Test
  void showsTheSizeOfFilesByDay() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='configured' today='2026-12-04'>"
        + "<log-directory name='app' path='/var/log/app' total='5' truncated='false'>"
        + sized("e1", "app.2026-12-01.0.log", 1000) + sized("e2", "app.2026-12-01.1.log", 500)
        + sized("e3", "app.log", 300)
        + "<log-file id='e4' name='app.2026-12-04.0.log.gz' size='200' reported-size='1200' datetime='2026-12-05T00:00:00Z' compressed='true'/>"
        + "<log-file id='e6' name='app.2026-12-03.0.log.gz' size='50' datetime='2026-12-04T00:00:00Z' compressed='true'/>"
        + "</log-directory>"
        + "<log-directory name='web' path='/var/log/web' total='1' truncated='false'>" + sized("e5", "web_2026_12_01.log", 2000) + "</log-directory>"
        + "</log-files>");
    String chart = html.substring(html.indexOf("<bar-chart"), html.indexOf("</bar-chart>"));
    assertEquals(",".repeat(26) + "3500,,50,1200", attribute(chart, "values"),
        "Summed across indexed names and directories, archives at their reported size, empty slots without a file");
    String labels = attribute(chart, "labels");
    assertEquals(30, labels.split(",").length, "The last 30 days: " + labels);
    assertTrue(labels.startsWith("2026-11-05,") && labels.endsWith(",2026-12-04"), "To today: " + labels);
    assertTrue(attribute(chart, "counts").endsWith(",3,0,1,1"), chart);
    assertEquals("2026-12-03", attribute(chart, "marked"), "Days with archives at their size on disk: " + chart);
    assertEquals("Includes archives at their size on disk", attribute(chart, "marked-label"), chart);
    assertTrue(chart.contains("role=\"img\"") && chart.contains("aria-describedby=\"log-days-description\""), chart);
    assertFalse(html.contains("log-days-table"), "No table: the files are listed under the chart");
    assertTrue(compact(html).contains("<dl id=\"log-days-description\" class=\"log-days-description\"><div><dt>Range</dt><dd>2026-11-05 to 2026-12-04</dd></div><div><dt>Average</dt><dd>1.6 KB a day</dd></div><div><dt>Largest</dt><dd>3.5 KB on 2026-12-01</dd></div><div><dt>No file</dt><dd>2026-11-05 to 2026-11-30, 2026-12-02</dd></div></dl>"), html);
    assertTrue(html.contains("<h2 id=\"log-days-title\">Size of files by date in their name <button type=\"button\" class=\"info-button link-button\" "
        + "popovertarget=\"log-days-about\" aria-label=\"About the size by date\">"), html);
    String about = html.substring(html.indexOf("<div id=\"log-days-about\" class=\"info-popover\" popover=\"\">"));
    assertTrue(about.indexOf("not the amount logged on that day") < about.indexOf("</div>"), "The explanation in a popover: " + about);
    assertTrue(html.contains("<section id=\"log-days\" class=\"panel log-days\" aria-labelledby=\"log-days-title\">"), "A panel of its own: " + html);
    assertTrue(html.indexOf("id=\"switch-logs\"") < html.indexOf("log-days-title")
        && html.indexOf("log-days-title") < html.indexOf("<section id=\"log-content\""), "Between the selector and the table of files: " + html);
    assertTrue(html.contains("Without a day in their name: 1 current file, app.log (300 bytes)."), html);
    assertFalse(html.contains("dated before"), html);
  }

  @Test
  void limitsTheSizeByDayTo30Days() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected' today='2026-12-31'><log-directory name='logs' path='/var/log' total='4' truncated='false'>"
        + sized("f1", "app.2026-12-31.log", 100) + sized("f2", "app.2026-12-02.log", 200)
        + sized("f3", "app.2026-12-01.log", 400) + sized("f4", "app.2026-01-15.log", 800)
        + "</log-directory></log-files>");
    String chart = html.substring(html.indexOf("<bar-chart"), html.indexOf("</bar-chart>"));
    String labels = attribute(chart, "labels");
    assertEquals(30, labels.split(",").length, labels);
    assertTrue(labels.startsWith("2026-12-02,") && labels.endsWith(",2026-12-31"), labels);
    assertTrue(attribute(chart, "values").startsWith("200,"), chart);
    assertTrue(html.contains("2 files dated before 2026-12-02, from 2026-01-15: 1.2 KB."), html);
  }

  @Test
  void endsTheSizeByDayOnTheLatestDayWithoutToday() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected'><log-directory name='logs' path='/var/log' total='1' truncated='false'>"
        + sized("f1", "app.2026-10-03.log", 100) + "</log-directory></log-files>");
    String labels = attribute(html.substring(html.indexOf("<bar-chart")), "labels");
    assertTrue(labels.startsWith("2026-09-04,") && labels.endsWith(",2026-10-03"), labels);
    assertTrue(compact(html).contains("<dl id=\"log-days-description\" class=\"log-days-description\"><div><dt>Range</dt><dd>2026-09-04 to 2026-10-03</dd></div><div><dt>Average</dt><dd>100 bytes a day</dd></div><div><dt>Largest</dt><dd>100 bytes on 2026-10-03</dd></div><div><dt>No file</dt><dd>2026-09-04 to 2026-10-02</dd></div></dl>"), "Shown for one day: " + html);
  }

  @Test
  void describesTheEssentials() throws Exception {
    StringBuilder files = new StringBuilder();
    for (int d = 1; d <= 9; d++) {
      long size = d == 3 ? 10_000 : d == 4 ? 5000 : d == 5 ? 100 : 1000;
      files.append(sized("u" + d, "app.2026-12-0" + d + ".log", size));
    }
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected' today='2026-12-10'><log-directory name='logs' path='/var/log' total='9' truncated='false'>"
        + files + "</log-directory></log-files>");
    assertTrue(compact(html).contains("<dl id=\"log-days-description\" class=\"log-days-description\"><div><dt>Range</dt><dd>2026-11-11 to 2026-12-10</dd></div><div><dt>Average</dt><dd>2.3 KB a day</dd></div><div><dt>Largest</dt><dd>10 KB on 2026-12-03</dd></div><div><dt>No file</dt><dd>2026-11-11 to 2026-11-30, 2026-12-10</dd></div></dl>"), html);
  }

  @Test
  void describesAtMostFourRunsOfDaysWithoutAFile() throws Exception {
    StringBuilder files = new StringBuilder();
    for (int d = 2; d <= 12; d += 2) files.append(sized("r" + d, String.format("app.2026-12-%02d.log", d), 100));
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected' today='2026-12-12'><log-directory name='logs' path='/var/log' total='6' truncated='false'>"
        + files + "</log-directory></log-files>");
    assertTrue(compact(html).contains("<dt>No file</dt><dd>2026-11-13 to 2026-12-01, 2026-12-03, 2026-12-05, 2026-12-07, and 2 other days</dd>"), html);
  }

  @Test
  void summarizesTheFilesWithoutADay() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected' today='2026-12-02'><log-directory name='logs' path='/var/log' total='8' truncated='true'>"
        + sized("g1", "app.2026-12-01.log", 100) + sized("g2", "app.2026-12-02.log", 100)
        + sized("g3", "app.log", 1000) + sized("g4", "error.log", 1000)
        + sized("g5", "audit-2026-11.log", 5000) + sized("g6", "audit-2026-10.log", 5000)
        + "<log-file id='g7' name='app.1.log.gz' size='700' datetime='2026-12-05T00:00:00Z' compressed='true'/>"
        + sized("g8", "app.2026-02-30.log", 50)
        + "</log-directory></log-files>");
    String chart = html.substring(html.indexOf("<bar-chart"), html.indexOf("</bar-chart>"));
    assertEquals(",".repeat(28) + "100,100", attribute(chart, "values"), "Only the days in the bars: " + chart);
    assertEquals("", attribute(chart, "marked"), chart);
    assertTrue(html.contains("Without a day in their name: 2 current files, app.log, error.log (2 KB); 2 monthly files (10 KB); "
        + "1 undated archive (700 bytes on disk); 1 file with another date (50 bytes)."), html);
    assertTrue(html.contains("Not all log files are listed, so only the days of the files listed are shown."), html);
  }

  @Test
  void showsNoSizeByDayWithoutADailyDate() throws Exception {
    String monthly = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='detected' today='2026-12-02'><log-directory name='logs' path='/var/log' total='2' truncated='false'>"
        + sized("h1", "audit-2026-11.log", 100) + sized("h2", "app.log", 100)
        + "</log-directory></log-files>");
    assertFalse(monthly.contains("<bar-chart"), monthly);
    assertFalse(monthly.contains("log-days"), monthly);
    String none = page("bzadmin-logs", "files", "logs-files", "ok", FILES);
    assertFalse(none.contains("<bar-chart"), none);
  }

  /** The HTML without the white space between tags. */
  private static String compact(String html) {
    return html.replaceAll(">\\s+<", "><");
  }

  /** The value of an attribute in the first start tag of an HTML fragment. */
  private static String attribute(String html, String name) {
    String start = " " + name + "=\"";
    int from = html.indexOf(start) + start.length();
    return html.substring(from, html.indexOf('"', from));
  }

  private static String sized(String id, String name, long size) {
    return "<log-file id='" + id + "' name='" + name + "' size='" + size + "' datetime='2026-12-05T00:00:00Z'/>";
  }

  private static String archive(String id, String name) {
    return "<log-file id='" + id + "' name='" + name + "' size='2048' datetime='2026-10-23T01:02:03Z' compressed='true'/>";
  }

  private static String compressed(String id, String label) {
    return "<option value=\"" + id + "\">" + label + " (2 KB, compressed)</option>";
  }

  private static String file(String id, String name) {
    return "<log-file id='" + id + "' name='" + name + "' size='2048' datetime='2026-10-23T01:02:03Z'/>";
  }

  private static String option(String id, String label) {
    return "<option value=\"" + id + "\">" + label + " (2 KB)</option>";
  }

  @Test
  void showsTheRecentEventsOrTheFilesView() throws Exception {
    String recent = logsPage("bzadmin-logs", "", RECENT, FILES);
    assertTrue(recent.contains("<a href=\"/ctx/bzadmin/logs.html\" class=\"choice active\" aria-current=\"page\">Recent</a>"), recent);
    assertTrue(recent.contains("<a href=\"/ctx/bzadmin/logs.html?view=files\" class=\"choice\">Files</a>"), recent);
    assertTrue(recent.contains("set-threshold"), recent);
    assertTrue(recent.contains("<label for=\"threshold-level\">Capture threshold</label>"), "Labels the select: " + recent);
    assertTrue(recent.contains("<select id=\"threshold-level\" name=\"threshold\">"), recent);
    assertTrue(recent.contains("Change<span class=\"visually-hidden\"> capture threshold</span></button>"), "Names what it changes: " + recent);
    assertFalse(recent.contains("switch-logs"), recent);

    String files = logsPage("bzadmin-logs", "files", RECENT, FILES);
    assertTrue(files.contains("<a href=\"/ctx/bzadmin/logs.html\" class=\"choice\">Recent</a>"), files);
    assertTrue(files.contains("<a href=\"/ctx/bzadmin/logs.html?view=files\" class=\"choice active\" aria-current=\"page\">Files</a>"), files);
    assertTrue(files.contains("switch-logs"), files);
    assertFalse(files.contains("set-threshold"), files);

    // A log file on its own page is in the Files view
    String raw = page("bzadmin-logs-raw", "", "logs-raw", "ok", "<no-log id='0123456789abcdef'/>");
    assertTrue(raw.contains("<a href=\"/ctx/bzadmin/logs.html?view=files\" class=\"choice active\" aria-current=\"page\">Files</a>"), raw);
  }

  @Test
  void explainsHowToRegisterLogFiles() throws Exception {
    String none = page("bzadmin-logs", "files", "logs-files", "ok", "<log-files origin='none'/>");
    assertTrue(none.contains("list their directories or files in the global property <code>berlioz.admin.logs</code>"), none);
    assertFalse(none.contains("switch-logs"), none);
    String configured = page("bzadmin-logs", "files", "logs-files", "ok", "<log-files origin='configured'/>");
    assertTrue(configured.contains("No log files in the directories and files of <code>berlioz.admin.logs</code>"), configured);
    assertTrue(configured.contains("The directories and files listed in the global property <code>berlioz.admin.logs</code>."), configured);
  }

  @Test
  void reportsATruncatedDirectory() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok",
        "<log-files origin='configured'><log-directory name='logs' path='/var/log' total='1001' truncated='true'>"
        + "<log-file id='0123456789abcdef' name='app.log' size='1' datetime='2026-10-23T01:02:03Z'/>"
        + "</log-directory></log-files>");
    assertTrue(html.contains("Only the 1 most recent of the 1,001 log files of <i>logs</i> are listed: open the others by name, <code>/ctx/bzadmin/logs/raw.html?name=logs/…</code>"), html);
  }

  @Test
  void rendersARawLogWithItsCursor() throws Exception {
    String html = page("bzadmin-logs-raw", "logs-raw", "ok",
        "<log id='0123456789abcdef' name='app.log' size='20' truncated='false' reset='false' cursor='00ff.12.3'>"
        + "<line position='0' n='1' level='WARN'>&lt;script&gt;one WARN</line><line position='9' n='2' incomplete='true'>two</line></log>");
    assertTrue(html.contains("Raw log: <a href=\"/ctx/bzadmin/logs/raw.html?name=app.log\"><i>app.log</i></a>"), html);
    assertTrue(html.contains("<form id=\"follow-log\" action=\"/ctx/bzadmin/logs/raw.html\">"), html);
    assertTrue(html.contains("name=\"id\" value=\"0123456789abcdef\""), html);
    assertTrue(html.contains("name=\"cursor\" value=\"00ff.12.3\""), html);
    assertTrue(html.contains("data-reset=\"false\""), html);
    assertTrue(html.contains("<pre class=\"rawlog\" data-reset=\"false\"><code><span class=\"warn\" data-position=\"0\" data-n=\"1\">&lt;script&gt;one WARN</span>\n"
        + "<span class=\"warn\" data-position=\"9\" data-n=\"2\" data-incomplete=\"true\">two</span>\n</code></pre>"), "One span per line, the numbers in data-n: " + html);
    assertTrue(html.contains("&lt;script&gt;one WARN"), "Escaped");
    assertTrue(html.indexOf("</pre>") < html.indexOf("id=\"follow-log\""), "The new lines are shown under the lines");
    // The first line of the file: the form for earlier lines is hidden until the page drops lines
    assertTrue(html.contains("<form id=\"earlier-log\" action=\"/ctx/bzadmin/logs/raw.html\" hidden>"), html);
  }

  @Test
  void offersTheWidthAndTextSizesOfARawLogToTheScript() throws Exception {
    String html = compact(page("bzadmin-logs-raw", "logs-raw", "ok",
        "<log id='0123456789abcdef' name='app.log' size='20' truncated='false' reset='false' cursor='00ff.12.3'>"
        + "<line position='0' n='1'>one</line></log>"));
    assertTrue(html.contains("<div class=\"rawlog-options\" hidden>"), "Hidden without script: " + html);
    assertTrue(html.contains("<input type=\"checkbox\" role=\"switch\" id=\"rawlog-wide\" autocomplete=\"off\"> Full width</label>"), html);
    assertTrue(html.contains("<option value=\"default\">Default</option><option value=\"smaller\">Smaller</option>"
        + "<option value=\"smallest\">Smallest</option>"), html);
    String missing = page("bzadmin-logs-raw", "logs-raw", "ok", "<no-log name='gone.log'/>");
    assertFalse(missing.contains("rawlog-options"), "Nothing to resize: " + missing);
  }

  @Test
  void marksTheConsoleLinesOfBerliozInARawLog() throws Exception {
    String html = page("bzadmin-logs-raw", "logs-raw", "ok",
        "<log id='0123456789abcdef' name='app.log' size='20' truncated='false' reset='false' cursor='00ff.12.3'>"
        + "<line position='0' level='ERROR'>ERROR broken</line>"
        + "<line position='1'>  at Example</line>"
        + "<line position='2'>[BERLIOZ_INIT] Starting Berlioz 1.0, Java 17</line>"
        + "<line position='3'>[BERLIOZ_INIT] OK   Mode        dev</line>"
        + "<line position='4' level='INFO'>[BERLIOZ_INIT] INFO Config      x = y</line>"
        + "<line position='5'>[BERLIOZ_INIT] FAIL Services    no service configuration</line>"
        + "<line position='6' level='WARN'>[BERLIOZ_INIT] WARN Config      x = y</line>"
        + "<line position='7'>[BERLIOZ_INIT] Failed to start after 1 ms</line>"
        + "<line position='8'>[BERLIOZ_INIT] Lifecycle: (!) Unable to access</line>"
        + "<line position='9'>[BERLIOZ_INIT] Config: FAIL -----</line>"
        + "<line position='10' level='WARN'>[BERLIOZ_INIT] WARN Config      x = y</line>"
        + "<line position='11'>printed by a library</line>"
        + "<line position='12' level='WARN'>WARN about [BERLIOZ_INIT]</line>"
        + "<line position='13'>  detail</line></log>");
    String[] classes = {"error", "error", "", "", "", "error", "warn", "error", "warn", "error", "warn", "", "warn", "warn"};
    for (int i = 0; i < classes.length; i++) {
      assertTrue(html.contains("<span class=\"" + classes[i] + "\" data-position=\"" + i + "\">"), "Line " + i + ": " + html);
    }
    assertTrue(html.contains("<span class=\"berlioz-prefix\">[BERLIOZ_INIT]</span> OK   Mode        dev</span>\n"), html);
    assertEquals(10, html.split("class=\"berlioz-prefix\"").length, "Only at the start of a line: " + html);
  }

  @Test
  void rendersARawLogWithEarlierLines() throws Exception {
    String html = page("bzadmin-logs-raw", "logs-raw", "ok",
        "<log id='0123456789abcdef' name='app.log' size='20' truncated='true' reset='false' cursor='00ff.20.0' before='00ff.12.0'>"
        + "<line position='12'>last</line></log>");
    assertTrue(html.contains("<form id=\"earlier-log\" action=\"/ctx/bzadmin/logs/raw.html\">"), html);
    assertTrue(html.contains("name=\"before\" value=\"00ff.12.0\""), html);
    assertTrue(html.contains("Earlier lines of the log file are not shown (line numbers are not available for large files)."), html);
    assertTrue(html.indexOf("id=\"earlier-log\"") < html.indexOf("<pre"), "Above the lines");
    assertFalse(html.contains("Only the last"), html);
    // Lines dropped but no line to read before (a line longer than a read)
    String bounded = page("bzadmin-logs-raw", "logs-raw", "ok",
        "<log id='0123456789abcdef' name='app.log' size='20' truncated='true' reset='false' cursor='00ff.20.0'><line position='12'>last</line></log>");
    assertTrue(bounded.contains("Only the last 1 lines of this log file are shown."), bounded);
  }

  @Test
  void rendersACompressedLog() throws Exception {
    String html = page("bzadmin-logs-raw", "logs-raw", "ok",
        "<log id='0123456789abcdef' name='app.1.log.gz' size='2000' compressed='true' truncated='true' reset='false' read='30000'"
        + " uncompressed-size='30000' before='00ff.12.3'><line position='12' n='3'>three</line><line position='18' n='4'>four</line></log>");
    assertFalse(html.contains("follow-log"), "No new lines: " + html);
    assertTrue(html.contains("A compressed archive, read from its start: 2 KB on disk, 30 KB uncompressed."), html);
    assertTrue(html.contains("Earlier lines of the log file are not shown."), "Numbered lines: " + html);
    assertTrue(html.contains("data-n=\"3\""), html);
    assertFalse(html.contains("alert"), html);
  }

  @Test
  void explainsWhyAnArchiveWasNotReadToItsEnd() throws Exception {
    String lines = "<line position='0' n='1'>one</line><line position='4' n='2'>two</line></log>";
    String head = "<log id='0123456789abcdef' name='app.1.log.gz' size='2000' compressed='true' truncated='false' reset='false' read='134217728' ";
    String output = page("bzadmin-logs-raw", "logs-raw", "ok", head + "stopped='output-limit' reported-size='300000000'>" + lines);
    assertTrue(output.contains("Reading stopped after 134.2 MB of uncompressed text, the limit of a read: the lines shown end at line 2, not at the end of the archive."
        + " The archive reports 300 MB uncompressed."), output);
    String input = page("bzadmin-logs-raw", "logs-raw", "ok", head + "stopped='input-limit'>" + lines);
    assertTrue(input.contains("Reading stopped at the limit of compressed data read"), input);
    assertFalse(input.contains("The archive reports"), input);
    String early = page("bzadmin-logs-raw", "logs-raw", "ok", head + "stopped='ends-early'>" + lines);
    assertTrue(early.contains("The archive ends early: it may still be being compressed, or it was cut short. The lines shown end at line 2."), early);
    String empty = page("bzadmin-logs-raw", "logs-raw", "ok", head + "stopped='ends-early'></log>");
    assertTrue(empty.contains("The archive ends before its first line"), empty);
    String corrupt = page("bzadmin-logs-raw", "logs-raw", "ok", head + "stopped='invalid'>" + lines);
    assertTrue(corrupt.contains("The archive is corrupt after line 2"), corrupt);
    String invalid = page("bzadmin-logs-raw", "logs-raw", "ok", head + "stopped='invalid'></log>");
    assertTrue(invalid.contains("This file cannot be read as gzip"), invalid);
    assertFalse(invalid.contains("uncompressed."), "Size unknown: " + invalid);
  }

  @Test
  void reportsAnUnknownOrBusyLog() throws Exception {
    String missing = page("bzadmin-logs-raw", "logs-raw", "not-found", "<no-log id='0123456789abcdef'/>");
    assertTrue(missing.contains("No such log file"), missing);
    String byName = page("bzadmin-logs-raw", "logs-raw", "not-found", "<no-log name='app.2026-10-23.log'/>");
    assertTrue(byName.contains("Raw log: <i>app.2026-10-23.log</i>"), byName);
    assertFalse(missing.contains("follow-log"), missing);
    String busy = page("bzadmin-logs-raw", "logs-raw", "service-unavailable", "<no-log id='0123456789abcdef' reason='busy'/>");
    assertTrue(busy.contains("Too many log files are being read"), busy);
    assertFalse(busy.contains("No such log file"), busy);
  }

  @Test
  void rendersTheRecentEvents() throws Exception {
    String html = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='DEBUG' root-level='INFO' capacity='256' captured='300'>"
        + "<event level='WARN' logger='org.example.Service' thread='main' timestamp='1792710123456' datetime='2026-10-22T23:02:03.456Z' message='&lt;script&gt;'>"
        + "<throwable class='java.lang.IllegalStateException' message='failed'><step>a.B.c(B.java:1)</step>"
        + "<cause class='java.io.IOException' omitted='3'><step>b.C.d(C.java:2)</step></cause></throwable></event>"
        + "<event level='INFO' logger='org.example.Service' thread='main' timestamp='1792710123457' datetime='2026-10-22T23:02:03.457Z' message='Hello'/>"
        + "</recent-logs>");
    assertTrue(html.contains("<p class=\"recent-events-note\"><span id=\"recent-threshold-note\">Events logged at <b>DEBUG</b> or above, kept in memory</span>"), "What is captured, in short: " + html);
    assertTrue(html.replaceAll("\\s+", " ").contains("<div id=\"recent-info-capture\" class=\"info-popover\" popover=\"\"><p>Captured from logback by an appender that bzadmin attaches to the root logger"), "The explanation in a popover: " + html);
    assertTrue(html.contains("popovertarget=\"recent-info-capture\""), html);
    assertTrue(html.contains("popovertarget=\"recent-info-capacity\" aria-label=\"About the events kept\""), "On the Captured metric: " + html);
    assertTrue(html.contains("<dt>Captured<button type=\"button\" class=\"info-button link-button\" popovertarget=\"recent-info-capacity\""), "The counts are a key metric: " + html);
    assertTrue(html.contains("</button></dt><dd class=\"key-metric-value\">300</dd>"), html);
    assertTrue(html.contains("the last 256 are kept, set by the global property <code>berlioz.admin.logs.recent-capacity</code>"), html);
    assertFalse(html.contains("2 shown"), html);
    assertTrue(html.contains("a DEBUG threshold captures the DEBUG events of that logger"), "Finer loggers: " + html);
    assertFalse(html.contains("Application level"), "In the Configuration view: " + html);
    assertTrue(html.indexOf("recent-info-capture\"") < html.indexOf("id=\"refresh-events\""), "Refresh after the note: " + html);
    assertTrue(html.contains("action=\"/ctx/bzadmin/api/logs/recent/threshold.xml\""), html);
    assertTrue(html.contains("<option value=\"DEBUG\" selected>DEBUG</option>"), html);
    assertTrue(html.contains("<option value=\"TRACE\">TRACE</option>"), html);
    assertTrue(html.contains("<option value=\"INFO\">INFO (default)</option>"), "The level constants: " + html);
    assertTrue(html.indexOf("id=\"refresh-events\"") < html.indexOf("recent-events-panel"), "Refresh outside the panel: " + html);
    // The chart, hidden until the script draws it from the time and level of the rows
    assertTrue(html.matches("(?s).*<section id=\"events-chart\" class=\"panel events-chart\" hidden aria-labelledby=\"events-chart-title\" data-now=\"\\d{13}\" data-offset=\"-?\\d+\" data-captured=\"300\">.*"), html);
    assertTrue(html.matches("(?s).*<details>\\s*<summary><h2 id=\"events-chart-title\">Events over time</h2></summary>\\s*<bar-chart .*"), "Closed at first: " + html);
    assertTrue(html.contains("aria-describedby=\"events-chart-note\" aria-details=\"events-table\" unit=\"events\"></bar-chart>"), html);
    assertTrue(html.contains("<table id=\"events-table\" class=\"basic-table events is-panel\""), html);
    assertTrue(html.contains("<td data-sort=\"1792710123456\">"), html);
    assertTrue(html.contains("&lt;script&gt;"), "Escaped");
    assertFalse(html.contains("<script>"), html);
    assertTrue(html.contains("<summary>java.lang.IllegalStateException: failed</summary>"), html);
    assertTrue(html.contains("    at a.B.c(B.java:1)\nCaused by: java.io.IOException\n    at b.C.d(C.java:2)\n    ... 3 more\n"), html);
    assertTrue(html.contains("<tr class=\"info\">"), html);

    String above = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='WARN' root-level='INFO' capacity='256' captured='0'/>");
    assertTrue(above.contains("Events logged at <b>WARN</b> or above"), above);
    assertTrue(logsPage("bzadmin-logs", "", RECENT, FILES).contains("Captured from logback 1.5.37 by"), "The version of logback");
    assertTrue(above.contains("<option value=\"WARN\" selected>WARN</option>"), above);
    assertTrue(page("bzadmin-logs-recent", "logs-recent", "ok", "<recent-logs backend='logback' threshold='OFF' capacity='256' captured='0'/>")
        .contains("<span id=\"recent-threshold-note\">Capture is off</span>"), "Off");
  }

  @Test
  void showsTheMostRecentEventsFirst() throws Exception {
    String html = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='INFO' root-level='INFO' capacity='256' captured='3'>"
        + "<event level='INFO' logger='org.example.Service' timestamp='1792710123000' datetime='2026-10-22T23:02:03Z' message='oldest'/>"
        + "<event level='INFO' logger='org.example.Service' timestamp='1792710124000' datetime='2026-10-22T23:02:04Z' message='same time, first'/>"
        + "<event level='INFO' logger='org.example.Service' timestamp='1792710124000' datetime='2026-10-22T23:02:04Z' message='same time, last'/>"
        + "</recent-logs>");
    assertTrue(html.indexOf("same time, last") < html.indexOf("same time, first"), "Reversed, not sorted by time: " + html);
    assertTrue(html.indexOf("same time, first") < html.indexOf("oldest"), html);
  }

  @Test
  void refreshesTheRecentEvents() throws Exception {
    String html = logsPage("bzadmin-logs", "", RECENT, FILES);
    assertTrue(html.contains("<button type=\"button\" data-href=\"/ctx/bzadmin/logs/recent.html\" id=\"refresh-events\""), html);
    assertTrue(html.contains("<dl class=\"key-metrics\" id=\"recent-metrics\">"), "Replaced with the events: " + html);
    assertTrue(html.contains("<span id=\"recent-threshold-note\">"), "Depends on the threshold: " + html);
    // What bzadmin-logs.js reads from the fetched page
    String fetched = page("bzadmin-logs-recent", "logs-recent", "ok", "<recent-logs backend='logback' threshold='INFO' root-level='INFO' capacity='256' captured='0'/>");
    assertTrue(fetched.contains("id=\"recent-metrics\""), fetched);
    assertTrue(fetched.contains("id=\"recent-threshold-note\""), fetched);
    assertTrue(fetched.contains("<tbody"), "An empty ring still replaces the rows: " + fetched);

    assertFalse(logsPage("bzadmin-logs", "files", RECENT, FILES).contains("refresh-events"), "Not in the Files view");
    assertFalse(page("bzadmin-logs", "logs-recent", "ok", "<no-recent-logs backend='nop'/>").contains("refresh-events"), "Nothing to refresh");
  }

  @Test
  void rendersTheFilterOfTheRecentEventsHidden() throws Exception {
    String html = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='INFO' root-level='INFO' capacity='256' captured='1'>"
        + "<event level='INFO' logger='org.example.service.OrderService' thread='http-worker-3' timestamp='1792710123000' datetime='2026-10-22T23:02:03Z' message='a'/>"
        + "</recent-logs>");
    // Shown by bzadmin-logs.js, so that there is no field that does nothing without script
    assertTrue(html.contains("<div class=\"events-filter\" hidden>"), html);
    assertTrue(html.contains("<label for=\"filter-events\">Filter events</label>"), "A visible label: " + html);
    assertTrue(html.contains("<input type=\"search\" id=\"filter-events\" maxlength=\"256\""), html);
    assertTrue(html.contains("aria-describedby=\"filter-events-status\""), html);
    assertTrue(html.contains("<span id=\"filter-events-status\" class=\"events-filter-status\" role=\"status\"></span></div>"), "In the filter: " + html);
    assertTrue(html.contains("<input type=\"checkbox\" role=\"switch\" id=\"filter-events-problems\""), "The warnings and errors only: " + html);
    assertTrue(html.contains("> Only warnings and errors</label>"), "A visible label: " + html);
    assertTrue(html.contains("<tr class=\"info\">"), "The level that the switch filters by: " + html);
    assertTrue(html.indexOf("<div class=\"panel recent-events-panel\">") < html.indexOf("filter-events"), "In the panel: " + html);
    // What the filter matches beyond the text shown: the full logger and thread names
    assertTrue(html.contains("title=\"org.example.service.OrderService (http-worker-3)\""), html);

    assertFalse(logsPage("bzadmin-logs", "files", RECENT, FILES).contains("filter-events"), "Not in the Files view");
    assertFalse(page("bzadmin-logs", "logs-recent", "ok", "<no-recent-logs backend='nop'/>").contains("filter-events"), "Nothing to filter");
  }

  @Test
  void abbreviatesTheLoggersOfKnownPackages() throws Exception {
    String html = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='INFO' root-level='INFO' capacity='256' captured='4'>"
        + "<event level='INFO' logger='org.pageseeder.berlioz.Init' thread='main' timestamp='1792710123000' datetime='2026-10-22T23:02:03Z' message='a'/>"
        + "<event level='INFO' logger='org.pageseeder.bzadmin.guard.Check' thread='main' timestamp='1792710123001' datetime='2026-10-22T23:02:03Z' message='b'/>"
        + "<event level='INFO' logger='org.hibernate.Version' thread='main' timestamp='1792710123002' datetime='2026-10-22T23:02:03Z' message='c'/>"
        + "<event level='INFO' logger='com.allette.Service' thread='main' timestamp='1792710123003' datetime='2026-10-22T23:02:03Z' message='d'/>"
        + "<event level='INFO' logger='org.pageseeder.bzindex.Indexer' thread='main' timestamp='1792710123004' datetime='2026-10-22T23:02:03Z' message='e'/>"
        + "</recent-logs>");
    assertTrue(html.contains("<abbr title=\"org.pageseeder.berlioz\">[berlioz]</abbr>.Init</td>"), html);
    assertTrue(html.contains("<abbr title=\"org.pageseeder.bzadmin\">[bzadmin]</abbr>.guard.Check</td>"), "Loggers are not normalized like generators: " + html);
    assertTrue(html.contains("<abbr title=\"org.hibernate\">[hibernate]</abbr>.Version</td>"), html);
    assertTrue(html.contains("(main)\">com.allette.Service</td>"), "Other packages in full: " + html);
    assertTrue(html.contains("<abbr title=\"org.pageseeder.bzindex\" class=\"origin-bzindex\">[bzindex]</abbr>.Indexer</td>"), "Bzindex in its own colour: " + html);
  }

  @Test
  void abbreviatesTheLoggersOfTheApplicationPackage() throws Exception {
    String events = "<recent-logs backend='logback' threshold='INFO' root-level='INFO' capacity='256' captured='4'>"
        + "<event level='INFO' logger='com.example.shop.web.Checkout' thread='main' timestamp='1792710123000' datetime='2026-10-22T23:02:03Z' message='a'/>"
        + "<event level='INFO' logger='com.example.shopping.Cart' thread='main' timestamp='1792710123001' datetime='2026-10-22T23:02:03Z' message='b'/>"
        + "<event level='INFO' logger='org.pageseeder.berlioz.Init' thread='main' timestamp='1792710123002' datetime='2026-10-22T23:02:03Z' message='c'/>"
        + "<event level='INFO' logger='org.pageseeder.bzindex.Indexer' thread='main' timestamp='1792710123003' datetime='2026-10-22T23:02:03Z' message='d'/>"
        + "</recent-logs>";
    String html = transform("bzadmin-logs-recent", "", content("logs-recent", "ok", events) + appPackage("com.example.shop"));
    assertTrue(html.contains("title=\"com.example.shop.web.Checkout (main)\"><abbr title=\"com.example.shop\" class=\"origin-app\">[app]</abbr>.web.Checkout</td>"),
        "The full name in the title, the subpackages kept: " + html);
    assertTrue(html.contains("(main)\">com.example.shopping.Cart</td>"), "Only at a package boundary: " + html);
    assertTrue(html.contains("<abbr title=\"org.pageseeder.berlioz\">[berlioz]</abbr>.Init</td>"), "Built-in aliases kept: " + html);
    assertFalse(html.contains("<content"), html);

    // The longest package wins: the built-in aliases under a wider root, the root on a tie
    String wide = transform("bzadmin-logs-recent", "", content("logs-recent", "ok", events) + appPackage("org.pageseeder"));
    assertTrue(wide.contains("<abbr title=\"org.pageseeder.berlioz\">[berlioz]</abbr>.Init</td>"), wide);
    String tie = transform("bzadmin-logs-recent", "", content("logs-recent", "ok", events) + appPackage("org.pageseeder.bzindex"));
    assertTrue(tie.contains("<abbr title=\"org.pageseeder.bzindex\" class=\"origin-app\">[app]</abbr>.Indexer</td>"), tie);

    // Not set or invalid: no [app]
    String invalid = transform("bzadmin-logs-recent", "", content("logs-recent", "ok", events)
        + "<content generator='org.pageseeder.bzadmin.application.GetApplicationPackage' name='application-package' target='main' status='ok'>"
        + "<application-package invalid='true'/></content>");
    assertFalse(invalid.contains("[app]"), invalid);
    assertTrue(invalid.contains("(main)\">com.example.shop.web.Checkout</td>"), invalid);
  }

  /** The content of GetApplicationPackage with a package root. */
  private static String appPackage(String root) {
    return "<content generator='org.pageseeder.bzadmin.application.GetApplicationPackage' name='application-package' target='main' status='ok'>"
        + "<application-package root='" + root + "'/></content>";
  }

  @Test
  void summarisesTheRecentEventsInKeyMetrics() throws Exception {
    String html = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='INFO' root-level='INFO' capacity='256' captured='1300'>"
        + "<event level='ERROR' logger='org.example.Old' timestamp='1792710123000' datetime='2026-10-22T23:02:03Z' message='a'/>"
        + "<event level='ERROR' logger='org.example.Last' timestamp='1792710124000' datetime='2026-10-22T23:02:04Z' message='b'/>"
        + "<event level='WARN' logger='org.example.Service' timestamp='1792710125000' datetime='2026-10-22T23:02:05Z' message='c'/>"
        + "</recent-logs>");
    assertTrue(html.contains("<div class=\"key-metric warning\"><dt>Errors</dt><dd class=\"key-metric-value\">2</dd>"
        + "<dd class=\"key-metric-detail\">In the last 3 events</dd>"), html);
    assertTrue(html.contains("<dt>Warnings</dt><dd class=\"key-metric-value\">1</dd>"), html);
    assertTrue(html.matches("(?s).*<dt>Last error</dt><dd class=\"key-metric-value\">\\d+ \\w+ ago</dd><dd class=\"key-metric-detail\">Last</dd>.*"), html);
    assertTrue(html.contains("<svg-icon name=\"info-circle\"></svg-icon></button></dt><dd class=\"key-metric-value\">1,300</dd>"
        + "<dd class=\"key-metric-detail\">Since startup; last 256 kept</dd>"), html);

    String errors = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs backend='logback' threshold='ERROR' root-level='INFO' capacity='256' captured='0'/>");
    assertTrue(errors.contains("<div class=\"key-metric\"><dt>Errors</dt><dd class=\"key-metric-value muted\">0</dd>"), errors);
    assertTrue(errors.contains("<dt>Warnings</dt><dd class=\"key-metric-value muted\" title=\"Not available\"><span role=\"img\" aria-label=\"Not available\">—</span></dd>"
        + "<dd class=\"key-metric-detail\">Not captured: the threshold is ERROR</dd>"), errors);
    assertTrue(errors.contains("<dt>Last error</dt><dd class=\"key-metric-value\">None</dd>"), errors);
  }

  /** Such as from Bastille's GetRecentLogsEvents, when the host still declares it for these services. */
  @Test
  void showsTheCapturedEventsAsNotAvailableWithoutTheirCount() throws Exception {
    String html = page("bzadmin-logs-recent", "logs-recent", "ok",
        "<recent-logs level='INFO'>"
        + "<event level='WARN' logger='org.example.Service' timestamp='1792710125000' datetime='2026-10-22T23:02:05Z' message='c'/>"
        + "</recent-logs>");
    assertFalse(html.contains("NaN"), html);
    assertTrue(html.contains("<svg-icon name=\"info-circle\"></svg-icon></button></dt><dd class=\"key-metric-value muted\" title=\"Not available\">"
        + "<span role=\"img\" aria-label=\"Not available\">—</span></dd><dd class=\"key-metric-detail\">Since startup</dd>"), html);
    assertTrue(html.contains("The events captured since the application started, of which only the most recent are kept"), html);
  }

  @Test
  void summarisesTheLogFilesInKeyMetrics() throws Exception {
    String html = logsPage("bzadmin-logs", "files", RECENT, "<log-files origin='detected'>"
        + "<log-directory name='logs' path='/var/log' total='3' truncated='true'>"
        + "<log-file id='0123456789abcdef' name='app.log' size='2048' datetime='2026-10-23T01:02:03Z'/>"
        + "<log-file id='1123456789abcdef' name='app.2026-10-20.log' size='3000000' datetime='2026-10-20T23:59:59Z'/>"
        + "</log-directory></log-files>");
    assertTrue(html.contains("<dt>Log files</dt><dd class=\"key-metric-value\">2</dd><dd class=\"key-metric-detail\">In 1 directory, not all listed</dd>"), html);
    assertTrue(html.contains("<dt>Total size</dt><dd class=\"key-metric-value\">3 MB</dd>"), html);
    assertTrue(html.contains("<dt>Largest</dt><dd class=\"key-metric-value\">3 MB</dd><dd class=\"key-metric-detail\">app.2026-10-20.log</dd>"), html);
    assertTrue(html.matches("(?s).*<dt>Last modified</dt><dd class=\"key-metric-value\">\\d+ \\w+ ago</dd><dd class=\"key-metric-detail\">app.log</dd>.*"), html);
    assertFalse(logsPage("bzadmin-logs", "", RECENT, FILES).contains("<dt>Log files</dt>"), "Not in the Recent view");
  }

  @Test
  void explainsUnsupportedRecentEvents() throws Exception {
    String html = page("bzadmin-logs", "logs-recent", "ok", "<no-recent-logs backend='org.slf4j.helpers.NOPLoggerFactory'/>");
    assertTrue(html.contains("Recent events need logback: the logging framework of this application is <code>org.slf4j.helpers.NOPLoggerFactory</code>."), html);
    assertFalse(html.contains("set-threshold"), html);
    String version = page("bzadmin-logs", "logs-recent", "ok", "<no-recent-logs backend='org.eclipse.jetty.logging.JettyLoggerFactory' version='10.0.26'/>");
    assertTrue(version.contains("is <code>org.eclipse.jetty.logging.JettyLoggerFactory</code> (version 10.0.26)."), version);
  }

  private static String page(String service, String name, String status, String content) throws Exception {
    return page(service, "", name, status, content);
  }

  private static String page(String service, String view, String name, String status, String content) throws Exception {
    return transform(service, view, content(name, status, content));
  }

  private static final String PROBLEMS = "<logging-configuration framework='logback' version='1.5.38' verdict='problems'>"
      + "<issue type='stopped-appender' severity='error' appender='a2' name='FILE'/>"
      + "<issue type='startup-file-failed' severity='warning' location='webinf' path='config/logback-test.xml'/>"
      + "<resets count='1' last='2026-11-10T01:01:59Z'/>";

  private static final String DETAILS = "<appender id='a2' name='FILE' class='ch.qos.logback.core.FileAppender' started='false' writes='false' file='/var/log/app.log' retention='time-limited' max-history='30' loggers='ROOT'/>"
      + "<appender id='a1' name='CONSOLE' class='ch.qos.logback.core.ConsoleAppender' started='true' writes='true' loggers='ROOT'/>"
      + "<loggers total='2'><logger name='ROOT' level='INFO' effective-level='INFO' additive='true' output='true' appenders='a1 a2'/>"
      + "<logger name='org.example.Isolated' effective-level='INFO' additive='false' output='false' appenders=''/></loggers>"
      + "<scan enabled='false'/>"
      + "<statuses since='reset' errors='1' warnings='0' infos='3'><status level='ERROR' time='2026-11-10T01:02:03Z' origin='ch.qos.logback.core.FileAppender'"
      + " message='openFile(/var/log/app.log) failed'><cause class='java.io.FileNotFoundException' message='Permission denied'/></status></statuses>"
      + "<startup initialised='true' framework='logback' backend='logback' configuration='file' mode='test' time='2026-11-10T01:02:00Z' current='true'>"
      + "<candidate framework='logback' location='webinf' path='config/logback-test.xml' outcome='failed' problem-count='1'/>"
      + "<candidate framework='logback' location='webinf' path='config/logback.xml' outcome='loaded' in-use='true'/></startup>";

  @Test
  void showsTheLoggingConfiguration() throws Exception {
    String html = transform("bzadmin-logs", "config", content("logs-config", "ok", PROBLEMS + DETAILS + "</logging-configuration>")
        + content("logs-files", "ok", FILES) + content("logs-recent", "ok", RECENT));
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs.html?view=config\" class=\"choice active\" aria-current=\"page\">Configuration</a>"), html);
    assertTrue(html.contains("<dl class=\"key-metrics\" id=\"logging-metrics\">"), html);
    assertTrue(html.contains("<dt>Implementation</dt><dd class=\"key-metric-value\">logback 1.5.38</dd><dd class=\"key-metric-detail\">[webinf]/config/logback.xml</dd>"), html);
    assertTrue(html.contains("<div class=\"key-metric warning\"><dt>Appenders writing</dt><dd class=\"key-metric-value\">1</dd><dd class=\"key-metric-detail\">Of 2, 1 not started</dd>"), html);
    assertTrue(html.contains("<dt>Root level</dt><dd class=\"key-metric-value\">INFO</dd><dd class=\"key-metric-detail\">1 other logger configured</dd>"), html);
    assertTrue(html.contains("<div class=\"key-metric warning\"><dt>Status errors</dt><dd class=\"key-metric-value\">1</dd><dd class=\"key-metric-detail\">0 warnings, since the last reset</dd>"), html);
    assertTrue(html.contains("<h2 id=\"logging-status-title\">Status <button type=\"button\" class=\"info-button link-button\" popovertarget=\"logging-status-about\""), html);
    assertTrue(html.contains("<div class=\"alert callout\"><p><svg-icon name=\"warning\"></svg-icon> <b>Logging has problems: some events may be lost.</b>"), html);
    assertFalse(html.contains("<span class=\"muted\">logback 1.5.38</span>"), "The implementation only in the key metrics: " + html);
    assertTrue(html.contains("The appender <code>FILE</code> is not started: logback drops its events."), html);
    assertTrue(html.replaceAll(">\\s+", ">").contains("<td>30 periods"), "Retention: " + html);
    assertTrue(html.contains("At startup, <code>[webinf]/config/logback-test.xml</code> failed to load, and Berlioz used a later file."), html);
    assertTrue(html.contains("<span class=\"tag warning\">not started</span>"), html);
    assertTrue(html.contains("<code>/var/log/app.log</code>"), html);
    assertTrue(html.contains("<code>org.example.Isolated</code>"), html);
    assertTrue(html.contains("<td>CONSOLE, FILE</td>"), "Appenders by name: " + html);
    assertTrue(html.contains("openFile(/var/log/app.log) failed"), html);
    assertTrue(html.contains("Caused by: java.io.FileNotFoundException: Permission denied"), html);
    assertTrue(html.contains("Berlioz configured logback with <code>[webinf]/config/logback.xml</code>."), html);
    assertTrue(html.contains("1: the details are in the startup log."), html);
    assertFalse(html.contains("logging-notice"), "No notice in the Configuration view: " + html);
    assertFalse(html.contains("set-threshold"), html);
    assertFalse(html.contains("switch-logs"), html);
  }

  @Test
  void showsANoticeInTheOtherViews() throws Exception {
    String config = content("logs-config", "ok", PROBLEMS + "</logging-configuration>");
    String recent = transform("bzadmin-logs", "", config + content("logs-files", "ok", FILES) + content("logs-recent", "ok", RECENT));
    assertTrue(recent.contains("<div class=\"alert callout logging-notice\" role=\"alert\">"), recent);
    assertTrue(recent.contains("<a href=\"/ctx/bzadmin/logs.html?view=config\">See the logging configuration</a>"), recent);
    assertTrue(recent.indexOf("logging-notice") < recent.indexOf("set-threshold"), "Above the view: " + recent);
    String files = transform("bzadmin-logs", "files", config + content("logs-files", "ok", FILES));
    assertTrue(files.contains("logging-notice"), files);

    String writing = transform("bzadmin-logs", "", content("logs-config", "ok",
        "<logging-configuration framework='logback' verdict='writing'><issue type='console-only' severity='warning'/><resets count='0'/></logging-configuration>")
        + content("logs-recent", "ok", RECENT));
    assertFalse(writing.contains("logging-notice"), writing);
    String unsupported = transform("bzadmin-logs", "", content("logs-config", "ok",
        "<logging-configuration framework='org.slf4j.helpers.NOPLoggerFactory' verdict='unsupported'/>") + content("logs-recent", "ok", RECENT));
    assertFalse(unsupported.contains("logging-notice"), unsupported);
  }

  @Test
  void showsAStartupThatNoLongerApplies() throws Exception {
    String html = page("bzadmin-logs", "config", "logs-config", "ok",
        "<logging-configuration framework='org.slf4j.helpers.NOPLoggerFactory' verdict='unsupported'>"
        + "<startup initialised='true' framework='logback' backend='nop' configuration='none' current='false' logger-factory='org.slf4j.helpers.NOPLoggerFactory'>"
        + "<candidate framework='logback' location='webinf' path='config/logback.xml' outcome='ignored'/></startup></logging-configuration>");
    assertTrue(html.contains("The logging configuration can only be inspected with logback."), html);
    assertTrue(html.contains("Logging was reconfigured after startup, so this record may no longer apply."), html);
    assertTrue(html.contains("SLF4J uses <code>nop</code> (<code>org.slf4j.helpers.NOPLoggerFactory</code>)."), html);
    assertTrue(html.contains(">ignored</span>"), html);
    assertTrue(html.contains("<dt>Implementation</dt><dd class=\"key-metric-value\">NOPLoggerFactory</dd><dd class=\"key-metric-detail\">Its own configuration</dd>"), "Without logback: " + html);
    assertTrue(html.contains("<dt>Appenders writing</dt><dd class=\"key-metric-value muted\" title=\"Not available\">"), html);
    assertTrue(html.contains("<dt>Status errors</dt><dd class=\"key-metric-value muted\" title=\"Not available\">"), html);
    String none = page("bzadmin-logs", "config", "logs-config", "ok",
        "<logging-configuration framework='logback' verdict='writing'><startup initialised='false'/></logging-configuration>");
    assertTrue(none.contains("Berlioz did not configure logging"), none);
    assertTrue(none.contains("<p class=\"logging-ok\"><svg-icon name=\"ok\"></svg-icon> Logging writes events.</p>"), none);
    assertFalse(none.contains("logging-issues"), "No issue: " + none);
    assertFalse(html.contains("logging-status-about"), "No popover without logback: " + html);
    String warnings = page("bzadmin-logs", "config", "logs-config", "ok",
        "<logging-configuration framework='logback' verdict='writing'><issue type='console-only' severity='warning'/></logging-configuration>");
    assertTrue(warnings.contains("<div class=\"warning callout\"><ul class=\"logging-issues\"><li class=\"warning\">Every appender that writes"), "No severity tag in the warning callout: " + warnings);
  }

  private static final String REQUEST_FILES = "<log-files origin='configured'><log-directory name='logs' path='/var/log' total='2' truncated='false'>"
      + "<log-file id='0123456789abcdef' name='2026_12_09.request.log' size='73400320' datetime='2026-12-09T23:59:59Z'/>"
      + "<log-file id='fedcba9876543210' name='app.log' size='2048' datetime='2026-12-10T01:02:03Z'/>"
      + "</log-directory></log-files>";

  private static final String REQUESTS = "<request-log id='0123456789abcdef' name='2026_12_09.request.log' size='73400320' read='73400320' partial='false' limit='134217728' limit-max='1073741824'"
      + " lines='12' recognized='10' unrecognized='2' matched='10' first='2026-12-09T00:00:02Z' last='2026-12-09T23:59:58Z'>"
      + "<filter/><formats><format name='extended-ncsa' count='10'/></formats>"
      + "<unrecognized-line n='1'>2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started</unrecognized-line>"
      + "<statuses><status code='200' class='2xx' count='6'/><status code='404' class='4xx' count='3'/><status code='503' class='5xx' count='1'/></statuses>"
      + "<ranges overflow='false' not-ip='1'><range count='8' cidr='203.0.113.0/24'/><range count='1' cidr='2001:db8::/48'/></ranges>"
      + "<addresses overflow='false'><address count='7' ip='203.0.113.7'/><address count='1' ip='proxy.example.org'/><other count='2' values='2'/></addresses>"
      + "<agents overflow='true'><agent count='5'>Mozilla/5.0 &amp; co</agent><agent count='2'>-</agent><other count='3'/></agents>"
      + "<agent-groups overflow='false'><agent-group count='4' kind='browser' name='Chrome 120 on macOS'/><agent-group count='3' kind='bot' name='Googlebot'/><agent-group count='2' kind='none' name='-'/><other count='1' values='1'/></agent-groups>"
      + "<paths overflow='false'><path count='6'>/index.html</path><path count='3'>/wp-admin/install.php</path><path count='1'>/x…</path></paths>"
      + "<methods overflow='false'><method count='8'>GET</method><method count='1'>POST</method><method count='1'>-</method></methods>"
      + "<directories overflow='false' not-path='1'><directory count='7'>/</directory><directory count='3'>/wp-admin/</directory></directories>"
      + "<referers overflow='false'><referer count='5'>-</referer><referer count='3'>https://www.google.com/search?q=a&amp;b</referer><referer count='1'>https://example.org/x…</referer><other count='1' values='1'/></referers>"
      + "<referer-hosts overflow='false' empty='2' not-url='1'><referer-host count='5' host='-'/><referer-host count='3' host='www.google.com'/><referer-host count='1' host='example.org'/></referer-hosts>"
      + "<hours zone='Australia/Sydney' day='2026-12-09' offset='+11:00' outside='3'><hour start='2026-12-09T00:00:00+11:00' count='4' count-2xx='3' count-3xx='0' count-4xx='1' count-5xx='0'/><hour start='2026-12-09T01:00:00+11:00' count='0' count-2xx='0' count-3xx='0' count-4xx='0' count-5xx='0'/><hour start='2026-12-09T02:00:00+11:00' count='6' count-2xx='3' count-3xx='0' count-4xx='2' count-5xx='1'/></hours>"
      + "<rows requested='1000' kept='2' dropped='0'>"
      + "<row n='11' ip='203.0.113.7' user='-' time='2026-12-09T23:59:41Z' method='GET' target='/a?b=&lt;c&gt;' protocol='HTTP/1.1' status='404' bytes='312' referer='-' agent='Mozilla/5.0'/>"
      + "<row n='12' ip='203.0.113.7' user='alice' time='2026-12-09T23:59:58Z' target='\\x16\\x03' status='400'/>"
      + "</rows></request-log>";

  @Test
  void linksRequestLogsFromTheFilesView() throws Exception {
    String html = page("bzadmin-logs", "files", "logs-files", "ok", REQUEST_FILES);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef\" class=\"button small hollow request-log-link\">Analyse requests</a>"), html);
    assertFalse(html.contains("requests.html?id=fedcba9876543210"), "Not app.log: " + html);
    String nav = logsPage("bzadmin-logs", "files", RECENT, REQUEST_FILES);
    assertTrue(nav.contains("<a href=\"/ctx/bzadmin/logs/requests.html\" class=\"choice\">Requests</a>"), nav);
  }

  @Test
  void selectsARequestLogWithoutAnalysingIt() throws Exception {
    String html = requests("", content("logs-requests", "ok", "<no-log reason='no-file'/>"));
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html\" class=\"choice active\" aria-current=\"page\">Requests</a>"), html);
    assertTrue(html.contains("<form id=\"request-log-form\" class=\"request-log-form\" action=\"/ctx/bzadmin/logs/requests.html\">"), html);
    assertTrue(html.contains("<option value=\"0123456789abcdef\">2026_12_09.request.log (73.4 MB)</option>"), html);
    assertTrue(html.contains("<input type=\"text\" id=\"request-ip\" name=\"ip\""), html);
    assertTrue(html.contains("<section id=\"request-log\"></section>"), html);
    assertFalse(html.contains("switch-logs"), "Not the Files view: " + html);
    assertTrue(html.contains("popovertarget=\"request-log-about\""), "The explanation is in a popover: " + html);
    assertFalse(html.contains("id=\"request-rows\""), "No selector for the number of requests: " + html);
    assertTrue(html.contains("<a id=\"request-log-clear\" class=\"button hollow\" href=\"/ctx/bzadmin/logs/requests.html\">Clear"), html);
  }

  @Test
  void listsOnlyTheRequestLogsUnlessAsked() throws Exception {
    String html = requests("", content("logs-requests", "ok", "<no-log reason='no-file'/>"));
    assertFalse(html.contains("<option value=\"fedcba9876543210\""), "Not app.log: " + html);
    assertTrue(html.contains("<input type=\"checkbox\" role=\"switch\" id=\"request-log-all\" name=\"all\" value=\"true\"> Show all log files"), html);
    String all = requests("<parameter name='all'>true</parameter>", content("logs-requests", "ok", "<no-log reason='no-file'/>"));
    assertTrue(all.contains("<option value=\"fedcba9876543210\">app.log (2 KB)</option>"), all);
    assertTrue(all.contains("id=\"request-log-all\" name=\"all\" value=\"true\" checked>"), all);
    // A file that is not named as a request log is listed with the others when selected
    String other = requests("<parameter name='id'>fedcba9876543210</parameter>", content("logs-requests", "ok", "<no-log reason='no-file'/>"));
    assertTrue(other.contains("<option value=\"fedcba9876543210\" selected>app.log"), other);
    assertTrue(other.contains("id=\"request-log-all\" name=\"all\" value=\"true\" checked>"), other);
    assertTrue(other.contains("href=\"/ctx/bzadmin/logs/requests.html?id=fedcba9876543210\">Clear"), other);
  }

  @Test
  void showsTheCountsOfARequestLog() throws Exception {
    String html = requestLog();
    assertTrue(html.contains("<option value=\"0123456789abcdef\" selected>2026_12_09.request.log"), "The file analysed is selected: " + html);
    assertTrue(html.contains("<dt>Requests</dt><dd class=\"key-metric-value\">10</dd><dd class=\"key-metric-detail\">Of 12 lines read</dd>"), html);
    assertTrue(html.contains("<div class=\"key-metric\"><dt>Format</dt><dd class=\"key-metric-value\">Extended NCSA</dd><dd class=\"key-metric-detail\">2 unrecognized lines</dd>"), "The format gives the lines not recognized, without a warning: " + html);
    assertFalse(html.contains("<dt>Unrecognized lines</dt>"), "At most four key metrics: " + html);
    String clean = requests("", content("logs-requests", "ok", REQUESTS.replace("unrecognized='2'", "unrecognized='0'")));
    assertTrue(clean.contains("<div class=\"key-metric\"><dt>Format</dt>"), clean);
    assertTrue(html.contains("<dt>Period</dt><dd class=\"key-metric-value\">00:00 – 23:59</dd><dd class=\"key-metric-detail\">2026-12-09</dd>"), html);
    assertTrue(html.contains("<dt>Read</dt><dd class=\"key-metric-value\">73.4 MB</dd><dd class=\"key-metric-detail\">The whole file</dd>"), html);
    assertTrue(html.contains("<span data-n=\"1\">2026-12-09 00:00:01.003:INFO:oejs.Server:main: Started</span>"), html);
  }

  @Test
  void showsTheStatusesAndHoursOfARequestLog() throws Exception {
    String html = requestLog();
    // Status: one colour per class, other classes together
    assertTrue(html.contains("<donut-chart values=\"6,0,3,1,0\" labels=\"2xx,3xx,4xx,5xx,Other\" aria-hidden=\"true\" center=\"10\" center-label=\"requests\">"), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;status=404\" title=\"Show only the requests with this status\">404</a>"), html);
    assertTrue(html.contains("<span class=\"request-key slot-4\"></span><a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;status=5xx\""), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"6\">60.0%</td>"), html);
    assertTrue(html.contains("<div class=\"request-chart request-status-codes\">"), html);
    // Hours, every hour shown, stacked by class of status from 5xx, on a linear or a log scale
    assertTrue(html.contains("unit=\"requests\" labels=\"2026-12-09 00:00,2026-12-09 01:00,2026-12-09 02:00\" series=\"5xx,4xx,3xx,2xx\" stacks=\"0,1,0,3;0,0,0,0;1,2,0,3\" scale=\"linear\" ticks=\"00,01,02\""), html);
    assertTrue(html.contains("<bar-chart class=\"request-hours-log\""), html);
    assertTrue(html.contains("scale=\"log\""), html);
    assertTrue(html.contains("id=\"show-hours-linear\" value=\"linear\" checked>"), html);
    assertTrue(html.contains("<p class=\"muted\">2026-12-09 · Australia/Sydney (UTC+11:00)</p>"), html);
  }

  @Test
  void showsTheClientsOfARequestLog() throws Exception {
    String html = requestLog();
    // Ranges and addresses, filters as links; names are not links
    // One Clients panel, addresses shown first, ranges by the switch
    assertEquals(1, html.split("<section class=\"panel request-clients\"", -1).length - 1, html);
    assertTrue(html.contains("id=\"show-client-addresses\" value=\"addresses\" checked>"), html);
    assertTrue(html.indexOf("class=\"request-client-addresses\"") < html.indexOf("class=\"request-client-ranges\""), html);
    assertFalse(html.contains("request-ranges-title"), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;ip=203.0.113.0%2F24\" title=\"Show only these requests\">203.0.113.0/24</a>"), html);
    assertTrue(html.contains("<td class=\"request-value\">proxy.example.org</td>"), html);
    assertTrue(html.contains("1 requests from clients logged by name"), html);
    assertTrue(html.contains("Other (2 values)"), html);
    assertFalse(html.contains("forwarded headers"), "No proxy, no note: " + html);
    // Each address can be copied; not a name
    assertTrue(html.contains("<button type=\"button\" class=\"link-button request-copy\" title=\"Copy the address\"><svg-icon name=\"copy\"></svg-icon><span class=\"visually-hidden\">Copy 203.0.113.7</span></button>"), html);
    assertEquals(1, html.split("title=\"Copy the address\"", -1).length - 1, "Not proxy.example.org: " + html);
    assertFalse(html.contains("request-internal"), "Public addresses: " + html);
    String proxied = requests("", content("logs-requests", "ok", REQUESTS.replace("<addresses overflow='false'>", "<addresses overflow='false' proxy='127.0.0.1'>")));
    assertTrue(proxied.contains("<p class=\"muted\">Most requests come from <code>127.0.0.1</code>, an internal address."), proxied);
    assertTrue(proxied.contains("<code>requestAttributesEnabled=\"true\"</code> on the <code>AccessLogValve</code>"), proxied);
  }

  @Test
  void mutesTheInternalClientsOfARequestLog() throws Exception {
    String html = requests("", content("logs-requests", "ok", REQUESTS
        .replace("<range count='1' cidr='2001:db8::/48'/>", "<range count='1' cidr='10.0.0.0/24' scope='private'/>")
        .replace("<address count='7' ip='203.0.113.7'/>", "<address count='7' ip='203.0.113.7' self='true'/><address count='1' ip='10.0.0.2' scope='private'/>")
        .replace("<row n='12' ip='203.0.113.7'", "<row n='12' ip='127.0.0.1' scope='loopback'")));
    assertTrue(html.contains("<tr class=\"request-internal\"><td class=\"request-value\"><a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;ip=10.0.0.2\" title=\"Show only these requests\">10.0.0.2</a> <span class=\"tag request-scope\">private</span>"), html);
    assertTrue(html.contains(">10.0.0.0/24</a> <span class=\"tag request-scope\">private</span>"), html);
    assertTrue(html.contains(">203.0.113.7</a> <span class=\"tag\" title=\"The address of this browser\">you</span>"), html);
    assertTrue(html.contains("<td class=\"request-client muted\" title=\"loopback address\">127.0.0.1"), html);
  }

  @Test
  void showsTheUserAgentsOfARequestLog() throws Exception {
    String html = requestLog();
    // User Agents, escaped; '-' is not a filter; the others after an overflow
    assertTrue(html.contains("agent=Mozilla%2F5.0%20%26%20co\" title=\"Show only these requests\">Mozilla/5.0 &amp; co</a>"), html);
    assertTrue(html.contains("<td class=\"request-value\">- (none)</td>"), html);
    assertTrue(html.contains("Too many different values to count each of them"), html);
    // User Agents by group first, then by string; a group is a filter, with its kind for robots and tools
    assertTrue(html.contains("id=\"show-agent-groups\" value=\"groups\" checked>"), html);
    assertTrue(html.indexOf("class=\"request-agent-groups\"") < html.indexOf("class=\"request-agent-strings\""), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;agent-group=Chrome%20120%20on%20macOS\" title=\"Show only these requests\">Chrome 120 on macOS</a></td>"), html);
    assertTrue(html.contains("title=\"Show only these requests\">Googlebot</a> <span class=\"tag\">bot</span></td>"), html);
  }

  @Test
  void showsThePathsOfARequestLog() throws Exception {
    String html = requestLog();
    // One Paths panel, paths shown first, directories by the switch
    assertEquals(1, html.split("<section class=\"panel request-paths\"", -1).length - 1, html);
    assertTrue(html.contains("id=\"show-path-paths\" value=\"paths\" checked>"), html);
    assertTrue(html.indexOf("class=\"request-path-paths\"") < html.indexOf("class=\"request-path-directories\""), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;path=%2Fwp-admin%2Finstall.php\" title=\"Show only these requests\">/wp-admin/install.php</a>"), html);
    // A path cut at its limit is matched by its start
    assertTrue(html.contains("path=%2Fx%2A\" title=\"Show only these requests\">/x…</a>"), html);
    // Each whole path can be copied as a URL on this host; not one cut at its limit
    assertTrue(html.contains("/wp-admin/install.php</a> <button type=\"button\" class=\"link-button request-copy\" data-copy=\"url\" title=\"Copy the URL\"><svg-icon name=\"copy\"></svg-icon><span class=\"visually-hidden\">Copy the URL of /wp-admin/install.php</span></button>"), html);
    assertEquals(2, html.split("data-copy=\"url\"", -1).length - 1, "Not /x…: " + html);
    // A directory is matched by the paths in it, but no filter selects the paths at the root only
    assertTrue(html.contains("path=%2Fwp-admin%2F%2A\" title=\"Show only these requests\">/wp-admin/</a>"), html);
    assertTrue(html.contains("<td class=\"request-value\">/</td>"), html);
    assertTrue(html.contains("1 requests for targets that are not paths"), html);
  }

  @Test
  void showsTheReferersOfARequestLog() throws Exception {
    String html = requestLog();
    // One Referrers panel, after the paths, hosts shown first, referrers as logged by the switch
    assertEquals(1, html.split("<section class=\"panel request-referers\"", -1).length - 1, html);
    assertTrue(html.indexOf("class=\"panel request-paths\"") < html.indexOf("class=\"panel request-referers\""), html);
    assertTrue(html.contains("id=\"show-referer-hosts\" value=\"hosts\" checked>"), html);
    assertTrue(html.indexOf("class=\"request-referer-hosts\"") < html.indexOf("class=\"request-referer-urls\""), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;referer-host=www.google.com\" title=\"Show only these requests\">www.google.com</a>"), html);
    // The requests without a referrer are a filter too
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;referer-host=-\" title=\"Show only these requests\">- (none)</a>"), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;referer=https%3A%2F%2Fwww.google.com%2Fsearch%3Fq%3Da%26b\" title=\"Show only these requests\">https://www.google.com/search?q=a&amp;b</a>"), html);
    // A referrer cut at its limit is matched by its start
    assertTrue(html.contains("referer=https%3A%2F%2Fexample.org%2Fx%2A\" title=\"Show only these requests\">https://example.org/x…</a>"), html);
    assertTrue(html.contains("1 requests with a referrer that is not a URL, such as a name or a path, are not counted by host."), html);
    assertTrue(html.contains("2 requests with an empty referrer are not counted by host; those without one are counted as <code>-</code>."), html);
    // The form: two fields under More filters, which opens when one is set, and the filter in effect
    assertTrue(html.contains("id=\"request-referer-host\" name=\"referer-host\" maxlength=\"256\""), html);
    assertTrue(html.contains("id=\"request-referer\" name=\"referer\" maxlength=\"1024\""), html);
    String set = requests("<parameter name='id'>0123456789abcdef</parameter><parameter name='referer-host'>www.google.com</parameter>",
        content("logs-requests", "ok", REQUESTS.replace("<filter/>", "<filter referer-host='www.google.com'/>")));
    assertTrue(set.contains("<details class=\"request-log-more\" open>"), set);
    assertTrue(set.contains("<span class=\"request-filter-name\">Referrer host</span> <code>www.google.com</code>"), set);
    assertTrue(set.contains("Remove the referrer host filter"), set);
    assertTrue(set.contains("&amp;method=POST&amp;referer-host=www.google.com\""), "The links keep the filter: " + set);
    // A host cut at its limit is shown, but no filter matches it
    String cut = requests("", content("logs-requests", "ok", REQUESTS.replace("host='example.org'", "host='example.org…'")));
    assertTrue(cut.contains("<td class=\"request-value\">example.org…</td>"), cut);
    assertFalse(cut.contains("referer-host=example.org"), cut);
    // NCSA only: no referrer, no panel
    String none = requests("", content("logs-requests", "ok", REQUESTS.replaceFirst("<referers .*?</referers>", "<referers overflow='false'/>")));
    assertFalse(none.contains("request-referers"), none);
  }

  @Test
  void showsTheCodesOfOneClassOfStatus() throws Exception {
    String statuses = "<statuses><status code='200' class='2xx' count='6'/><status code='404' class='4xx' count='3'/><status code='503' class='5xx' count='1'/></statuses>";
    // Every status in one class: the codes, the most common first, in shades of the class
    String codes = requests("", content("logs-requests", "ok", REQUESTS.replace(statuses,
        "<statuses><status code='401' class='4xx' count='2'/><status code='404' class='4xx' count='5'/><status code='400' class='4xx' count='2'/></statuses>")));
    assertTrue(codes.contains("<div class=\"request-chart request-status-codes is-single-class class-slot-3\">"), codes);
    assertTrue(codes.contains("<donut-chart values=\"5,2,2\" labels=\"404,400,401\" aria-hidden=\"true\" center=\"10\" center-label=\"requests\">"), codes);
    assertTrue(codes.contains("<span class=\"request-key shade-1\"></span><a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;status=4xx\""), codes);
    assertTrue(codes.contains("<span class=\"request-key shade-3\"></span>"), codes);
    // More than six codes: the five most common, then the others together
    StringBuilder many = new StringBuilder("<statuses>");
    for (int i = 0; i < 8; i++) many.append("<status code='40").append(i).append("' class='4xx' count='").append(10 - i).append("'/>");
    many.append("</statuses>");
    String others = requests("", content("logs-requests", "ok", REQUESTS.replace(statuses, many.toString())));
    assertTrue(others.contains("<donut-chart values=\"10,9,8,7,6,12\" labels=\"400,401,402,403,404,Other 4xx\" aria-hidden=\"true\" center=\"10\" center-label=\"requests\">"), others);
    assertEquals(3, others.split("request-key shade-6").length - 1, others);
    // A class beyond 5xx keeps the chart of the classes
    String other = requests("", content("logs-requests", "ok", REQUESTS.replace(statuses, "<statuses><status code='101' class='1xx' count='4'/></statuses>")));
    assertTrue(other.contains("labels=\"2xx,3xx,4xx,5xx,Other\""), other);
    assertFalse(other.contains("is-single-class"), other);
  }

  @Test
  void showsTheFormatOfARequestLog() throws Exception {
    // Every line recognized: the format says what the log has
    String recognized = REQUESTS.replace("unrecognized='2'", "unrecognized='0'");
    String extended = requests("", content("logs-requests", "ok", recognized));
    assertTrue(extended.contains("<dt>Format</dt><dd class=\"key-metric-value\">Extended NCSA</dd><dd class=\"key-metric-detail\">With referrer and User Agent</dd>"), extended);
    String format = "<format name='extended-ncsa' count='10'/>";
    String ncsa = requests("", content("logs-requests", "ok", recognized.replace(format, "<format name='ncsa' count='10'/>")));
    assertTrue(ncsa.contains("<dt>Format</dt><dd class=\"key-metric-value\">NCSA</dd><dd class=\"key-metric-detail\">Without referrer or User Agent</dd>"), ncsa);
    // The most common format, and the lines in the others
    String mixed = "<format name='extended-ncsa' count='7'/><format name='ncsa' count='3'/>";
    String others = requests("", content("logs-requests", "ok", recognized.replace(format, mixed)));
    assertTrue(others.contains("<div class=\"key-metric\"><dt>Format</dt><dd class=\"key-metric-value\">Extended NCSA</dd><dd class=\"key-metric-detail\">3 lines in another format</dd>"), others);
    String one = requests("", content("logs-requests", "ok", recognized.replace(format, "<format name='ncsa' count='9'/><format name='extended-ncsa' count='1'/>")));
    assertTrue(one.contains("<dt>Format</dt><dd class=\"key-metric-value\">NCSA</dd><dd class=\"key-metric-detail\">1 line in another format</dd>"), one);
    // Lines in no format, and in another
    String both = requests("", content("logs-requests", "ok", REQUESTS.replace(format, mixed)));
    assertTrue(both.contains("<div class=\"key-metric\"><dt>Format</dt><dd class=\"key-metric-value\">Extended NCSA</dd><dd class=\"key-metric-detail\">2 unrecognized, 3 in another format</dd>"), both);
    String single = requests("", content("logs-requests", "ok", REQUESTS.replace("unrecognized='2'", "unrecognized='1'")));
    assertTrue(single.contains("<dd class=\"key-metric-detail\">1 unrecognized line</dd>"), single);
  }

  @Test
  void showsTheMethodsOfARequestLog() throws Exception {
    String html = requestLog();
    // The Status panel shows the statuses first, the methods by the switch
    assertTrue(html.contains("id=\"show-status-codes\" value=\"statuses\" checked>"), html);
    assertTrue(html.indexOf("request-status-codes") < html.indexOf("class=\"request-status-methods\""), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;method=POST\" title=\"Show only these requests\">POST</a>"), html);
    // The request lines without a method are a filter too
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;method=-\" title=\"Show only these requests\">- (none)</a>"), html);
    String none = requests("", content("logs-requests", "ok", REQUESTS.replaceFirst("<methods .*?</methods>", "")));
    assertFalse(none.contains("show-status-methods"), "No methods, no switch: " + none);
    // A method cut at its limit is shown, but no filter matches it
    String cut = requests("", content("logs-requests", "ok", REQUESTS.replace("<method count='1'>POST</method>", "<method count='1'>POSTX…</method>")));
    assertTrue(cut.contains("<td class=\"request-value\">POSTX…</td>"), cut);
    assertFalse(cut.contains("method=POSTX"), cut);
  }

  @Test
  void selectsAnHourFromTheChartOrTheTable() throws Exception {
    String html = requestLog();
    // The chart: a link for each hour with requests, '-' for the others
    assertTrue(html.contains(" links=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;hour=0 - /ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;hour=2\""
        + " link-action=\"show only this hour\""), html);
    // The table: the same links, in the tab order
    assertTrue(html.contains("<td data-sort=\"2026-12-09T02:00:00+11:00\"><a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;hour=2\""
        + " title=\"Show only the requests in this hour, on any day\">2026-12-09 02:00</a></td>"), html);
    assertTrue(html.contains("<td data-sort=\"2026-12-09T01:00:00+11:00\">2026-12-09 01:00</td>"), "No request, no link: " + html);
    // The form: a select under More filters, with the hour in the filters in effect
    assertTrue(html.contains("<select id=\"request-hour\" name=\"hour\"><option value=\"\">All day</option><option value=\"0\">00:00–01:00</option>"), html);
    assertTrue(html.contains("<option value=\"23\">23:00–24:00</option>"), html);
    String set = requests("<parameter name='id'>0123456789abcdef</parameter><parameter name='hour'>14</parameter>",
        content("logs-requests", "ok", REQUESTS.replace("<filter/>", "<filter hour='14'/>")));
    assertTrue(set.contains("<option value=\"14\" selected>14:00–15:00</option>"), set);
    assertTrue(set.contains("<details class=\"request-log-more\" open>"), set);
    assertTrue(set.contains("<span class=\"request-filter-name\">Hour</span> <code>14:00–15:00</code>"), set);
    assertTrue(set.contains("&amp;ip=203.0.113.0%2F24&amp;hour=14\""), "The links keep the hour: " + set);
  }

  @Test
  void keepsTheLessUsedFiltersUnderMoreFilters() throws Exception {
    String html = requestLog();
    assertTrue(html.contains("<details class=\"request-log-more\"><summary>More filters</summary>"), "Closed without any of them: " + html);
    int more = html.indexOf("class=\"request-log-more\"");
    // In the order Method, Path, User Agent group, Hour
    int method = html.indexOf("id=\"request-method\"");
    int path = html.indexOf("id=\"request-path\"");
    int group = html.indexOf("id=\"request-agent-group\"");
    int hour = html.indexOf("id=\"request-hour\"");
    assertTrue(more < method && method < path && path < group && group < hour, html);
    assertTrue(html.indexOf("id=\"request-agent\"") < more, "User Agent contains stays in the main row: " + html);
    String set = requests("<parameter name='id'>0123456789abcdef</parameter><parameter name='method'>POST</parameter>",
        content("logs-requests", "ok", REQUESTS.replace("<filter/>", "<filter method='POST'/>")));
    assertTrue(set.contains("<details class=\"request-log-more\" open><summary>More filters<span class=\"muted\"> (1 set)</span></summary>"), set);
    assertTrue(set.contains("id=\"request-method\" name=\"method\" maxlength=\"256\" placeholder=\"POST\""), set);
    assertTrue(set.contains("<span class=\"request-filter-name\">Method</span> <code>POST</code>"), set);
    assertTrue(set.contains("&amp;ip=203.0.113.0%2F24&amp;method=POST\""), "The links keep the method: " + set);
  }

  @Test
  void showsTheFirstCountsUntilAskedForMore() throws Exception {
    // 25 addresses returned of 30, the first 10 shown; 12 ranges without Other, the first 10 shown
    StringBuilder addresses = new StringBuilder("<addresses overflow='false'>");
    for (int i = 1; i <= 25; i++) addresses.append("<address count='").append(1000 + 30 - i).append("' ip='203.0.113.").append(i).append("'/>");
    addresses.append("<other count='5' values='5'/></addresses>");
    StringBuilder ranges = new StringBuilder("<ranges overflow='false' not-ip='0'>");
    for (int i = 1; i <= 12; i++) ranges.append("<range count='").append(13 - i).append("' cidr='198.51.").append(i).append(".0/24'/>");
    ranges.append("</ranges>");
    String log = REQUESTS
        .replaceFirst("<ranges .*?</ranges>", ranges.toString())
        .replaceFirst("<addresses .*?</addresses>", addresses.toString());
    String html = requests("", content("logs-requests", "ok", log));
    // The 11th address is hidden until the switch is on
    assertTrue(html.contains("<tr><td class=\"request-value\"><a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;ip=203.0.113.10\""), html);
    assertTrue(html.contains("<tr class=\"request-more\"><td class=\"request-value\"><a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;ip=203.0.113.11\""), html);
    assertTrue(html.contains("<label><input type=\"checkbox\" role=\"switch\"> Show the top 25</label>"), html);
    assertTrue(html.contains("<label><input type=\"checkbox\" role=\"switch\"> Show the top 12</label>"), html);
    // Other while hidden counts the 15 hidden addresses (1019 down to 1005) and the others
    assertTrue(html.contains("<tr class=\"request-other request-other-shown\"><td data-sort=\"\">Other (20 values)</td><td class=\"number\" data-sort=\"15185\">15,185</td>"), html);
    assertTrue(html.contains("<tr class=\"request-other request-other-all\"><td data-sort=\"\">Other (5 values)</td><td class=\"number\" data-sort=\"5\">5</td>"), html);
    // Ranges have no Other of their own: only the one of the hidden ranges (2 + 1)
    assertTrue(html.contains("<tr class=\"request-other request-other-shown\"><td data-sort=\"\">Other (2 values)</td><td class=\"number\" data-sort=\"3\">3</td>"), html);
    // A table with no more values than shown has no switch and one Other
    assertFalse(html.contains("Show the top 3<"), "Not for the groups: " + html);
    assertTrue(html.contains("<tr class=\"request-other\"><td data-sort=\"\">Other (1 value)</td>"), html);
  }

  @Test
  void showsTheRequestsOfARequestLog() throws Exception {
    String html = requestLog();
    // Rows, most recent first
    assertTrue(html.indexOf("23:59:58") < html.indexOf("23:59:41"), html);
    // The query in a lighter colour than the path
    assertTrue(html.contains("<td class=\"request-value\"><b>GET</b> /a<span class=\"muted\">?b=&lt;c&gt;</span></td>"), html);
    assertTrue(html.contains("<td class=\"request-client\">203.0.113.7<span class=\"muted\"> (alice)</span></td>"), html);
    assertTrue(html.contains("<time datetime=\"2026-12-09T23:59:41Z\">2026-12-09 23:59:41</time>"), html);
    // Each status tag in the colour of its class in the chart
    assertTrue(html.contains("<span class=\"tag request-status slot-3\">404</span>"), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"-1\">—</td>"), "No bytes: " + html);
    assertTrue(html.contains("<input type=\"checkbox\" role=\"switch\" id=\"show-request-details\">"), html);
    assertTrue(html.contains("The last 2 of the 10 requests that match. Bytes are as logged by the server: Jetty's default format includes the response headers"), html);
  }

  @Test
  void keepsTheFiltersInTheLinks() throws Exception {
    String filtered = REQUESTS.replace("<filter/>", "<filter status='4xx' agent='bot'/>").replace("matched='10'", "matched='4'")
        .replace("requested='1000'", "requested='5000'");
    String html = requests("<parameter name='id'>0123456789abcdef</parameter><parameter name='status'>4xx</parameter><parameter name='agent'>bot</parameter>"
        + "<parameter name='rows'>5000</parameter>", content("logs-requests", "ok", filtered));
    assertTrue(html.contains("href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;status=4xx&amp;ip=203.0.113.0%2F24&amp;agent=bot&amp;rows=5000\""), html);
    // Each filter in effect with a link that removes it and keeps the others and the number of rows
    assertTrue(html.contains("<span id=\"request-filters-label\" class=\"request-filters-label\">Filtered by</span>"), html);
    assertTrue(html.contains("aria-labelledby=\"request-filters-label\""), html);
    assertTrue(html.contains("<li class=\"request-filter\"><span class=\"request-filter-name\">Status</span> <code>4xx</code>"
        + "<a class=\"request-filter-remove\" href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;agent=bot&amp;rows=5000\" title=\"Remove this filter\">"
        + "<svg-icon name=\"close\"></svg-icon><span class=\"visually-hidden\">Remove the status filter</span></a></li>"), html);
    assertTrue(html.contains("<span class=\"request-filter-name\">User Agent</span> <code>bot</code>"
        + "<a class=\"request-filter-remove\" href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;status=4xx&amp;rows=5000\""), html);
    assertTrue(html.indexOf(">Status</span>") < html.indexOf(">User Agent</span>"), "In the order of the generator: " + html);
    String grouped = requests("", content("logs-requests", "ok", REQUESTS.replace("<filter/>", "<filter agent-group='Googlebot'/>")));
    assertTrue(grouped.contains("<span class=\"request-filter-name\">User Agent group</span> <code>Googlebot</code>"), grouped);
    assertTrue(grouped.contains("<span class=\"visually-hidden\">Remove the User Agent group filter</span>"), "A proper name keeps its case: " + grouped);
    assertTrue(grouped.contains("href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef\" title=\"Remove this filter\""), "Removing the only filter: " + grouped);
    assertFalse(grouped.contains("Show every request"), "One filter, one way to remove it: " + grouped);
    assertTrue(grouped.contains("&amp;agent-group=Googlebot\""), grouped);
    String byPath = requests("<parameter name='id'>0123456789abcdef</parameter><parameter name='path'>/wp-admin/*</parameter>",
        content("logs-requests", "ok", REQUESTS.replace("<filter/>", "<filter path='/wp-admin/*'/>")));
    assertTrue(byPath.contains("<span class=\"request-filter-name\">Path</span> <code>/wp-admin/*</code>"), byPath);
    assertTrue(byPath.contains("id=\"request-path\" name=\"path\" maxlength=\"1024\""), byPath);
    assertTrue(byPath.contains("value=\"/wp-admin/*\""), "The form keeps the path: " + byPath);
    assertTrue(byPath.contains("<details class=\"request-log-more\" open><summary>More filters<span class=\"muted\"> (1 set)</span></summary>"), "A path opens More filters: " + byPath);
    assertTrue(byPath.contains("&amp;ip=203.0.113.0%2F24&amp;path=%2Fwp-admin%2F%2A\""), "The links keep the path: " + byPath);
    assertTrue(html.contains("<a class=\"request-filters-clear\" href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;rows=5000\">Show every request</a>"), html);
    assertTrue(html.contains("<dd class=\"key-metric-detail\">Match, of 10 read</dd>"), html);
    assertTrue(html.contains("value=\"4xx\""), "The form keeps the filters: " + html);
    assertTrue(html.contains("<input type=\"hidden\" name=\"rows\" value=\"5000\">"), "The form keeps the number of requests: " + html);
    String none = requests("", content("logs-requests", "ok", filtered.replace("matched='4'", "matched='0'")));
    assertTrue(none.contains("<p class=\"info callout\">No request matches the filters.</p>"), none);
    assertFalse(none.contains("donut-chart"), none);
  }

  @Test
  void saysWhatTheCountsCover() throws Exception {
    String partial = requests("", content("logs-requests", "ok", REQUESTS.replace("read='73400320' partial='false'", "read='1000' partial='true' from='73399320'")));
    assertTrue(partial.contains("the counts cover its last 1 KB of 73.4 MB, from 2026-12-09 00:00:02, not the whole file."), partial);
    assertTrue(partial.contains("<div class=\"key-metric warning\"><dt>Read</dt>"), partial);
    assertTrue(partial.contains("To read more, raise the global property <code>berlioz.admin.logs.analysis-limit</code>."), partial);
    String most = requests("", content("logs-requests", "ok", REQUESTS.replace("partial='false'", "partial='true' from='1'").replace("limit='134217728'", "limit='1073741824'")));
    assertTrue(most.contains("This is the most that an analysis can read."), most);
    assertFalse(most.contains("berlioz.admin.logs.analysis-limit"), most);
    String stopped = requests("", content("logs-requests", "ok", REQUESTS.replace("partial='false'", "partial='false' compressed='true' stopped='output-limit' reported-size='300000000'")));
    assertTrue(stopped.contains("the counts cover the first part of the archive, up to 2026-12-09 23:59:58."), stopped);
    assertTrue(stopped.contains("The archive reports 300 MB uncompressed."), stopped);
    assertTrue(stopped.contains("berlioz.admin.logs.analysis-limit"), stopped);
    String early = requests("", content("logs-requests", "ok", REQUESTS.replace("partial='false'", "partial='false' compressed='true' stopped='ends-early'")));
    assertFalse(early.contains("berlioz.admin.logs.analysis-limit"), "A higher limit would not help");
    String none = requests("", content("logs-requests", "ok",
        "<request-log id='0123456789abcdef' name='app.log' size='10' read='10' partial='false' lines='2' recognized='0' unrecognized='2' matched='0'>"
        + "<filter/><formats/><statuses/><ranges overflow='false' not-ip='0'/><addresses overflow='false'/><agents overflow='false'/><hours zone='UTC' outside='0'/>"
        + "<rows requested='1000' kept='0' dropped='0'/></request-log>"));
    assertTrue(none.contains("No line of this file is a request in the extended NCSA or NCSA format."), none);
    assertTrue(none.contains("<dt>Format</dt><dd class=\"key-metric-value muted\" title=\"Not available\">"), none);
    assertTrue(none.contains("<dt>Period</dt><dd class=\"key-metric-value muted\" title=\"Not available\">"), none);
    assertFalse(none.contains("Most recent requests"), none);
  }

  @Test
  void explainsWhyARequestLogCannotBeAnalysed() throws Exception {
    String invalid = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='ip'/>"));
    assertTrue(invalid.contains("The address filter is not valid"), invalid);
    assertTrue(invalid.contains("<option value=\"0123456789abcdef\" selected>"), "The file stays selected: " + invalid);
    String status = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='status'/>"));
    assertTrue(status.contains("The status filter is not valid"), status);
    String hour = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='hour'/>"));
    assertTrue(hour.contains("The hour filter is not valid"), hour);
    String method = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='method'/>"));
    assertTrue(method.contains("The method filter is not valid"), method);
    String path = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='path'/>"));
    assertTrue(path.contains("The path filter is not valid: it has more than 1024 characters."), path);
    String referer = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='referer'/>"));
    assertTrue(referer.contains("The referrer filter is not valid: it has more than 1024 characters."), referer);
    String host = requests("", content("logs-requests", "bad-request", "<no-log id='0123456789abcdef' reason='invalid-filter' parameter='referer-host'/>"));
    assertTrue(host.contains("The referrer host filter is not valid: it has more than 256 characters."), host);
    String busy = requests("", content("logs-requests", "service-unavailable", "<no-log id='0123456789abcdef' reason='busy'/>"));
    assertTrue(busy.contains("Too many log files are being read"), busy);
    String missing = requests("", content("logs-requests", "not-found", "<no-log id='0123456789abcdef'/>"));
    assertTrue(missing.contains("No such log file"), missing);
  }

  /**
   * A summary over three hours in Sydney: 11:00 and 11:05 with requests, nothing from 11:10 to
   * 12:55, then 13:00 with a server error and a robot; clients in two hours.
   */
  private static final String TREND = "<request-trend id='0123456789abcdef' name='2026_12_09.request.log' size='4096' read='4096' complete='true'"
      + " lines='6' recognized='5' no-time='0' outside='0' first='2026-12-09T11:00:01+11:00' last='2026-12-09T13:04:59+11:00' zone='Australia/Sydney' step='300'>"
      + "<buckets>"
      + "<bucket start='2026-12-09T11:00:00+11:00' count='2' count-2xx='2' count-3xx='0' count-4xx='0' count-5xx='0' bytes='1500000' robots='0'/>"
      + "<bucket start='2026-12-09T11:05:00+11:00' count='1' count-2xx='0' count-3xx='0' count-4xx='1' count-5xx='0' bytes='300' robots='0'/>"
      + "<bucket start='2026-12-09T13:00:00+11:00' count='2' count-2xx='1' count-3xx='0' count-4xx='0' count-5xx='1' bytes='200' robots='1'/>"
      + "</buckets>"
      + "<clients precision='10'><hour start='2026-12-09T11:00:00+11:00' estimate='2'>AAAA</hour><hour start='2026-12-09T13:00:00+11:00' estimate='1'>AAAA</hour></clients>"
      + "</request-trend>";

  @Test
  void showsTheTrendsOfARequestLog() throws Exception {
    String html = trend(TREND);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/trends.html\" class=\"choice active\" aria-current=\"page\">Trends</a>"), html);
    assertTrue(html.contains("<form id=\"trend-form\" class=\"trend-form\" action=\"/ctx/bzadmin/logs/trends.html\">"), html);
    assertTrue(html.contains("<span class=\"trend-log\">Request log <code>logs/*.request.log</code></span><input type=\"hidden\" name=\"log\" value=\"logs/*.request.log\">"), html);
    assertFalse(html.contains("name=\"period\""), "No choice of period: " + html);
    assertTrue(html.contains("<label class=\"trend-day\"><input type=\"checkbox\" name=\"day\" value=\"2026-12-09\" aria-describedby=\"trend-size-2026-12-09\" checked><span class=\"trend-day-week\">Wed</span> <span class=\"trend-day-date\">9 Dec</span></label><span class=\"trend-day-size\" id=\"trend-size-2026-12-09\">92.3 MB</span>"), "The day shown is checked: " + html);
    assertTrue(html.contains("<label class=\"trend-day\"><input type=\"checkbox\" name=\"day\" value=\"2026-12-08\" aria-describedby=\"trend-size-2026-12-08\"><span class=\"trend-day-week\">Tue</span>"), html);
    assertTrue(html.contains("id=\"trend-size-2026-12-08\" title=\"Compressed archive: its size on disk\">4.1 KB gz</span>"), "An archive: " + html);
    assertFalse(html.contains("trend-size-2026-12-07"), "No size without a file: " + html);
    assertTrue(html.contains("<input type=\"checkbox\" name=\"day\" value=\"2026-12-07\" disabled><span class=\"trend-day-week\">Mon</span> <span class=\"trend-day-date\">7 Dec</span><span class=\"visually-hidden\"> (no file)</span>"), "A day without a file: " + html);
    assertTrue(html.contains("<span class=\"tag\">Beta</span></h2>"), html);
    assertTrue(html.contains("<dt>Requests</dt><dd class=\"key-metric-value\">5</dd><dd class=\"key-metric-detail\">20.0% from robots and tools</dd>"), html);
    assertTrue(html.contains("<div class=\"key-metric warning\"><dt>Server errors</dt><dd class=\"key-metric-value\">20.0%</dd>"), html);
    assertTrue(html.contains("<dt>Busiest hour</dt><dd class=\"key-metric-value\">11:00</dd><dd class=\"key-metric-detail\">3 requests and about 2 clients</dd>"), html);
    String metrics = html.substring(html.indexOf("id=\"trend-metrics\""), html.indexOf("</dl>", html.indexOf("id=\"trend-metrics\"")));
    assertEquals(4, metrics.split("<dt>", -1).length - 1, "Four key metrics: " + metrics);
    assertTrue(html.contains("<dt>Quietest hour</dt><dd class=\"key-metric-value\">12:00</dd><dd class=\"key-metric-detail\">0 requests in the hour</dd>"), "An hour without requests is shown: " + html);
    assertTrue(html.contains("<p class=\"info callout\">1 line is missing from the trends: not a request, or a time that cannot be read.</p>"), html);
    assertFalse(html.contains("is not a request"), "One callout, not a note per file: " + html);
    assertTrue(html.contains("<p class=\"muted\">2026-12-09 · Australia/Sydney (UTC+11:00)</p>"), html);
    assertFalse(html.contains("AAAA"), "No sketch in the page: " + html);
  }

  @Test
  void chartsTheRequestsOfTheDayEveryFiveMinutesFromMidnight() throws Exception {
    String html = trend(TREND);
    assertTrue(html.contains("<h3 id=\"trend-requests-title\">Requests per hour, by <span id=\"trend-requests-interval\">5</span> minutes</h3>"), html);
    assertTrue(html.contains("<input type=\"radio\" name=\"trend-requests-measure\" id=\"show-trend-total\" value=\"total\" checked> Total"), html);
    assertTrue(html.contains("<input type=\"radio\" name=\"trend-requests-measure\" id=\"show-trend-4xx\" value=\"4xx\"> 4xx"), html);
    // The intervals, shown by the script, which adds up the slots of 5 minutes in the page
    assertTrue(html.contains("<fieldset class=\"request-clients-switch trend-interval-switch\" hidden>"), html);
    assertTrue(html.contains("<input type=\"radio\" name=\"trend-requests-interval\" value=\"5\" checked> 5 min"), html);
    assertTrue(html.contains("<input type=\"radio\" name=\"trend-requests-interval\" value=\"30\"> 30 min"), html);
    assertTrue(html.contains("<bar-chart class=\"trend-chart trend-requests-total\" type=\"line\" role=\"img\" aria-label=\"Requests per hour, by 5 minutes\" aria-details=\"trend-hours-table\" unit=\"requests\""
        + " labels=\"2026-12-09 00:00,2026-12-09 00:05,"), html);
    assertEquals(288, count(html, "class=\"trend-chart trend-requests-total\"", "labels=\"", "2026-12-09"), "The whole day: " + html);
    // Before 11:00 and after 13:00, the file says nothing: gaps, not zeros
    assertTrue(html.contains(" values=\"" + ",".repeat(132) + "2,1,0,0,"), html);
    assertTrue(html.contains(",0,0,2" + ",".repeat(131) + "\" ticks=\"00,"), html);
    assertTrue(html.contains(",,,\" interval=\"5\"></bar-chart>"), "Drawn as rates an hour: " + html);
    // A chart for each status class, on its own scale
    assertTrue(html.contains("aria-label=\"Requests with status 4xx per hour, by 5 minutes\" aria-details=\"trend-hours-table\" unit=\"requests\""), html);
    String errors = html.substring(html.indexOf("class=\"trend-chart trend-requests-4xx\""));
    assertTrue(errors.contains(" values=\"" + ",".repeat(132) + "0,1,0,"), errors);
    assertFalse(html.contains("emphasis="), "One day, no average: " + html);
    assertFalse(html.contains("trend-legend"), html);
    assertTrue(html.contains(" ticks=\"00" + ",".repeat(36) + "03" + ",".repeat(36) + "06" + ",".repeat(36) + "09"), "Every 3 hours: " + html);
    assertTrue(html.contains("<bar-chart class=\"trend-chart trend-clients-chart\" type=\"line\" role=\"img\" aria-label=\"Active clients by hour, estimated\" aria-details=\"trend-hours-table\" unit=\"clients\" labels=\"2026-12-09 00:00,2026-12-09 01:00,"), html);
    assertTrue(html.contains(" values=\"" + ",".repeat(11) + "2,0,1" + ",".repeat(10) + "\" ticks=\"00,01,02,"), html);
    assertTrue(html.contains("<a href=\"/ctx/bzadmin/logs/requests.html?id=0123456789abcdef&amp;hour=13\" title=\"Analyse the requests in this hour, on any day\">2026-12-09 13:00</a>"), html);
    assertTrue(html.contains("<td data-sort=\"2026-12-09 12:00\">2026-12-09 12:00</td>"), "No link without requests: " + html);
    assertFalse(html.contains("2026-12-09 10:00</td>"), "No row for an hour the file does not cover: " + html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"2\">About 2</td>"), html);
    assertFalse(html.contains("on other days"), html);
  }

  @Test
  void showsTheDayInTheNameOfTheFile() throws Exception {
    // A file named by the GMT day, in Sydney: from 11:00 on the day of its name to 11:00 the next day
    String html = trend(TREND.replace("</buckets>", "<bucket start='2026-12-10T10:55:00+11:00' count='4' count-2xx='4' count-3xx='0' count-4xx='0' count-5xx='0' bytes='10' robots='0'/></buckets>"));
    assertTrue(html.contains("<p class=\"muted\">2026-12-09 · Australia/Sydney (UTC+11:00)</p>"), html);
    assertTrue(html.contains("<dt>Requests</dt><dd class=\"key-metric-value\">5</dd>"), "The requests of the day: " + html);
    assertTrue(html.contains("4 requests of this file are on other days: the trends show one day, from midnight in the time zone of the server"), html);
    // The file goes on the next day: covered up to midnight
    assertTrue(html.contains(",0,0,2" + ",0".repeat(131) + "\" ticks=\"00,"), html);
  }

  @Test
  void showsTheDayOfTheLastRequestWithoutADateInTheName() throws Exception {
    String html = trend("<request-trend id='0123456789abcdef' name='access.log' size='10' read='10' complete='true' lines='2' recognized='2' no-time='0' outside='0'"
        + " first='2026-12-09T00:00:00Z' last='2026-12-12T00:00:00Z' zone='UTC' step='300'><buckets>"
        + bucket("2026-12-09T00:00:00Z", 1) + bucket("2026-12-12T00:00:00Z", 1) + "</buckets><clients precision='10'/></request-trend>");
    assertTrue(html.contains("<p class=\"muted\">2026-12-12 · UTC</p>"), html);
    assertEquals(288, count(html, "class=\"trend-chart trend-requests-total\"", "labels=\"", "2026-12-12"), html);
    // Covered from midnight, the file having started before, to the last request
    assertTrue(html.contains(" values=\"1" + ",".repeat(287) + "\""), html);
    assertTrue(html.contains("1 request of this file is on other days"), html);
  }

  @Test
  void addsUpTheRepeatedHourWhenClocksGoBack() throws Exception {
    // 2026-04-05 in Sydney: 02:00 twice, at +11:00 then +10:00
    String html = trend("<request-trend id='0123456789abcdef' name='2026_04_05.request.log' size='10' read='10' complete='true' lines='2' recognized='2' no-time='0' outside='0'"
        + " first='2026-04-05T02:10:00+11:00' last='2026-04-05T02:10:00+10:00' zone='Australia/Sydney' step='300'><buckets>"
        + bucket("2026-04-05T02:10:00+11:00", 1) + bucket("2026-04-05T02:10:00+10:00", 1) + "</buckets>"
        + "<clients precision='10'><hour start='2026-04-05T02:00:00+11:00' estimate='1'>AAAA</hour><hour start='2026-04-05T02:00:00+10:00' estimate='1'>AAAA</hour></clients></request-trend>");
    assertTrue(html.contains(" values=\"" + ",".repeat(26) + "2" + ",".repeat(261) + "\""), html);
    assertTrue(html.contains(" values=\",,1" + ",".repeat(21) + "\""), html);
    assertTrue(html.contains("<p class=\"muted\">2026-04-05 · Australia/Sydney (UTC+11:00)</p>"), html);
  }

  @Test
  void showsAProxyInPlaceOfTheClients() throws Exception {
    String html = trend(TREND.replace("step='300'>", "step='300' proxy='10.0.0.2'>"));
    assertTrue(html.contains("Most requests come from <code>10.0.0.2</code>, an internal address: the clients cannot be told apart."), html);
    assertFalse(html.contains("unit=\"clients\""), html);
    assertTrue(html.contains("<dt>Busiest hour</dt><dd class=\"key-metric-value\">11:00</dd><dd class=\"key-metric-detail\">3 requests</dd>"), "No clients behind a proxy: " + html);
  }

  @Test
  void saysWhatTheTrendsCover() throws Exception {
    String partial = trend(TREND.replace("read='4096'", "read='2048' from='2048'"));
    assertTrue(partial.contains("the trends cover its last 2 KB of 4.1 KB, from 2026-12-09 11:00:01, not the whole file."), partial);
    String outside = trend(TREND.replace("outside='0'", "outside='3'"));
    assertTrue(outside.contains("3 requests are not shown: a summary covers at most 15 days from the first request."), outside);
    String cut = trend(TREND.replace("read='4096'", "read='4096' compressed='true' stopped='ends-early'"));
    assertTrue(cut.contains("The archive ends early"), cut);
    String none = trend("<request-trend id='0123456789abcdef' name='app.log' size='10' read='10' complete='true' lines='2' recognized='0' no-time='0' outside='0' zone='UTC' step='300'>"
        + "<buckets/><clients precision='10'/></request-trend>");
    assertTrue(none.contains("No line of this file is a request"), none);
    assertFalse(none.contains("<bar-chart"), none);
  }

  @Test
  void comparesSeveralDaysWithTheirAverage() throws Exception {
    // The day before, with requests at 11:00 only: 6 of them, and 4 clients
    String before = TREND.replace("2026-12-09", "2026-12-08").replace("2026_12_09", "2026_12_08").replace("id='0123456789abcdef'", "id='fedcba9876543210'")
        .replace("<bucket start='2026-12-08T11:05:00+11:00' count='1' count-2xx='0' count-3xx='0' count-4xx='1' count-5xx='0' bytes='300' robots='0'/>", "")
        .replace("<bucket start='2026-12-08T13:00:00+11:00' count='2' count-2xx='1' count-3xx='0' count-4xx='0' count-5xx='1' bytes='200' robots='1'/>", "")
        .replace("count='2' count-2xx='2'", "count='6' count-2xx='6'").replace("last='2026-12-08T13:04:59+11:00'", "last='2026-12-08T11:04:59+11:00'")
        .replace("estimate='2'", "estimate='4'").replace("<hour start='2026-12-08T13:00:00+11:00' estimate='1'>AAAA</hour>", "");
    String html = days(before + TREND, "2026-12-08", "2026-12-09");
    assertTrue(html.contains("<h2>Trends: 2 days <span class=\"tag\">Beta</span></h2>"), html);
    assertTrue(html.contains("<p class=\"muted\">2 days, from Tue 8 Dec to Wed 9 Dec · Australia/Sydney (UTC+11:00)</p>"), html);
    assertTrue(html.contains("<dt>Requests a day</dt><dd class=\"key-metric-value\">6</dd><dd class=\"key-metric-detail\">Average of 2 days, none complete; 9.1% from robots and tools</dd>"), html);
    assertTrue(html.contains("<dt>Busiest hour</dt><dd class=\"key-metric-value\">11:00</dd><dd class=\"key-metric-detail\">4.5 requests and about 3 clients on average; up to 6, on Tue 8 Dec</dd>"), html);
    assertTrue(html.contains("<dt>Quietest hour</dt><dd class=\"key-metric-value\">12:00</dd><dd class=\"key-metric-detail\">0 requests in the hour on average</dd>"), html);
    assertTrue(html.contains("<bar-chart class=\"trend-chart trend-requests-total\" type=\"line\" role=\"img\" aria-label=\"Requests per hour, by 5 minutes, 2 days and their average\" aria-details=\"trend-hours-table\" unit=\"requests\""
        + " labels=\"00:00,00:05,"), html);
    assertTrue(html.contains(" series=\"Tue 8 Dec,Wed 9 Dec,Average\" emphasis=\"Average\""), html);
    // 11:00: 6 and 2, an average of 4; 11:05: the day before ends, so the average is that of the day after
    assertTrue(html.contains(" stacks=\"" + ",,;".repeat(132) + "6,2,4;,1,1;,0,0;"), html);
    assertTrue(html.contains("<span class=\"trend-legend-item\"><span class=\"trend-swatch trend-swatch-average\"></span>Average of 2 days</span>"), html);
    assertTrue(html.contains("<summary>By hour, as a table: the average of 2 days</summary>"), html);
    assertTrue(html.contains("<td data-sort=\"11:00\">11:00</td><td class=\"number\" data-sort=\"4.5\">4.5</td>"), "11:00: 6 requests, then 3: " + html);
    assertFalse(html.contains("hour=11"), "No link to the requests of one file: " + html);
    assertFalse(html.contains("on other days"), html);
  }

  @Test
  void averagesTheRequestsOfTheDaysCoveredWhole() throws Exception {
    // The 8th covered from midnight to midnight with 20 requests; the 9th only around noon
    String whole = "<request-trend id='0123456789abcde8' name='2026_12_08.request.log' size='10' read='10' complete='true' lines='20' recognized='20' no-time='0' outside='0'"
        + " first='2026-12-08T00:00:00Z' last='2026-12-08T23:59:00Z' zone='UTC' step='300'><buckets>"
        + bucket("2026-12-08T00:00:00Z", 10) + bucket("2026-12-08T23:55:00Z", 10) + "</buckets><clients precision='10'/></request-trend>";
    String part = "<request-trend id='0123456789abcde9' name='2026_12_09.request.log' size='10' read='10' complete='true' lines='4' recognized='4' no-time='0' outside='0'"
        + " first='2026-12-09T12:00:00Z' last='2026-12-09T12:00:00Z' zone='UTC' step='300'><buckets>"
        + bucket("2026-12-09T12:00:00Z", 4) + "</buckets><clients precision='10'/></request-trend>";
    String html = days(whole + part, "2026-12-08", "2026-12-09");
    assertTrue(html.contains("<dt>Requests a day</dt><dd class=\"key-metric-value\">20</dd><dd class=\"key-metric-detail\">Average of 1 complete day of 2; 0.0% from robots and tools</dd>"), html);
    assertTrue(html.contains("<dt>Busiest hour</dt><dd class=\"key-metric-value\">00:00</dd><dd class=\"key-metric-detail\">10 requests on average; up to 10, on Tue 8 Dec</dd>"), "No clients without an estimate: " + html);
  }

  @Test
  void computesEachDayFromItsOwnFile() throws Exception {
    // Three days covered whole, in UTC, with 10, 40 and 70 requests: half at midnight, half at 23:55
    StringBuilder summaries = new StringBuilder();
    int[] counts = {10, 40, 70};
    for (int i = 0; i < 3; i++) {
      String date = "2026-12-0" + (7 + i);
      summaries.append("<request-trend id='0123456789abcde").append(7 + i).append("' name='").append(date.replace('-', '_')).append(".request.log' size='10' read='10' complete='true'")
          .append(" lines='").append(counts[i]).append("' recognized='").append(counts[i]).append("' no-time='0' outside='0' first='").append(date).append("T00:00:00Z' last='").append(date)
          .append("T23:59:00Z' zone='UTC' step='300'><buckets>").append(bucket(date + "T00:00:00Z", counts[i] / 2)).append(bucket(date + "T23:55:00Z", counts[i] / 2))
          .append("</buckets><clients precision='10'/></request-trend>");
    }
    String html = days(summaries.toString(), "2026-12-07", "2026-12-08", "2026-12-09");
    assertTrue(html.contains("<dt>Requests a day</dt><dd class=\"key-metric-value\">40</dd><dd class=\"key-metric-detail\">Average of 3 days; 0.0% from robots and tools</dd>"), html);
    assertTrue(html.contains("<dt>Busiest hour</dt><dd class=\"key-metric-value\">00:00</dd><dd class=\"key-metric-detail\">20 requests on average; up to 35, on Wed 9 Dec</dd>"), html);
    // Each day its own line, and their average
    assertTrue(html.contains(" series=\"Mon 7 Dec,Tue 8 Dec,Wed 9 Dec,Average\""), html);
    assertTrue(html.contains(" stacks=\"5,20,35,20;0,0,0,0;"), html);
    assertTrue(html.contains(";5,20,35,20\""), html);
  }

  @Test
  void comparesDaysWhenTheFirstHasNoRequests() throws Exception {
    // The day before, an empty file: no slots of its own
    String empty = "<request-trend id='0123456789abcde8' name='2026_12_08.request.log' size='0' read='0' complete='true' lines='0' recognized='0' no-time='0' outside='0'"
        + " zone='Australia/Sydney' step='300'><buckets/><clients/></request-trend>";
    String html = days(empty + TREND, "2026-12-08", "2026-12-09");
    assertTrue(html.contains("<h2>Trends: 2 days <span class=\"tag\">Beta</span></h2>"), html);
    assertTrue(html.contains("<dt>Requests a day</dt><dd class=\"key-metric-value\">3</dd><dd class=\"key-metric-detail\">Average of 2 days, none complete; 20.0% from robots and tools</dd>"), html);
    assertTrue(html.contains(" labels=\"00:00,00:05,"), "The times of the day with requests: " + html);
    assertTrue(html.contains("<td data-sort=\"11:00\">11:00</td>"), "The average of the days that cover the hour: " + html);
  }

  @Test
  void keepsTheLineOfEachDayWhenOneHasNoRequests() throws Exception {
    String before = TREND.replace("2026-12-09", "2026-12-08").replace("2026_12_09", "2026_12_08").replace("id='0123456789abcdef'", "id='0123456789abcde8'");
    String empty = "<request-trend id='0123456789abcde9' name='2026_12_09.request.log' size='0' read='0' complete='true' lines='0' recognized='0' no-time='0' outside='0'"
        + " zone='Australia/Sydney' step='300'><buckets/><clients/></request-trend>";
    String html = days(before + empty, "2026-12-08", "2026-12-09");
    assertTrue(html.contains(" series=\"Tue 8 Dec,Wed 9 Dec,Average\" emphasis=\"Average\""), "The empty day is named from its file: " + html);
    // 11:00: 2 requests on the day before, none known on the empty day, and their average
    assertTrue(html.contains(" stacks=\"" + ",,;".repeat(132) + "2,,2;1,,1;"), "Each day keeps its place: " + html);
  }

  @Test
  void explainsWhyThereAreNoTrends() throws Exception {
    String none = trends("", content("logs-trends", "ok", "<request-trends/>"));
    assertTrue(none.contains("No daily request log: the Trends view shows request logs with a date in their name"), none);
    assertTrue(none.contains("<section id=\"request-trend\"></section>"), none);
    String busy = trends("", content("logs-trends", "service-unavailable", "<request-trends log='logs/*.request.log' start='2026-12-03' end='2026-12-09'>"
        + "<series key='logs/*.request.log' selected='true'/><day date='2026-12-09' id='0123456789abcdef' name='2026_12_09.request.log' selected='true'/><no-log reason='busy'/></request-trends>"));
    assertTrue(busy.contains("Too many log files are being read"), busy);
    assertTrue(busy.contains("<label class=\"trend-day\"><input type=\"checkbox\" name=\"day\" value=\"2026-12-09\" checked>"), busy);
    // The page of the summary itself lists no files: the view without the form
    String file = OverlayXslt.transform(new StreamSource(new StringReader("<root service='bzadmin-logs-trends-file' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/logs/trends/file.html'/><path context='/ctx' info='/bzadmin/logs/trends/file' extension='.html'/>"
        + "<http-parameters/><berlioz version='0.14.4' mode='test'/></header>" + content("logs-trend", "ok", TREND) + "</root>")));
    assertFalse(file.contains("trend-form"), file);
    assertTrue(file.contains("class=\"trend-chart trend-requests-total\""), file);
    assertFalse(file.contains("AAAA"), file);
  }

  /** The number of times a text occurs after a start and a field in it, up to the end of the attribute. */
  private static int count(String html, String start, String field, String text) {
    int from = html.indexOf(field, html.indexOf(start)) + field.length();
    String value = html.substring(from, html.indexOf('"', from));
    return value.split(text, -1).length - 1;
  }

  private static String bucket(String start, int count) {
    return "<bucket start='" + start + "' count='" + count + "' count-2xx='" + count + "' count-3xx='0' count-4xx='0' count-5xx='0' bytes='10' robots='0'/>";
  }

  /** The Trends view of a summary of 2026-12-09, selected. */
  private static String trend(String summary) throws Exception {
    return days(summary, "2026-12-09");
  }

  /** The Trends view of summaries, the days from 2026-12-03 to 2026-12-09 with a file on the 8th and 9th, those given selected. */
  private static String days(String summaries, String... selected) throws Exception {
    StringBuilder xml = new StringBuilder("<request-trends log='logs/*.request.log' start='2026-12-03' end='2026-12-09'>"
        + "<series key='logs/*.request.log' selected='true'/>");
    for (int d = 3; d <= 9; d++) {
      String date = "2026-12-0" + d;
      xml.append("<day date='").append(date).append('\'');
      if (d >= 8) xml.append(" id='0123456789abcde").append(d).append("' name='2026_12_0").append(d).append(d == 8 ? ".request.log.gz' size='4096' compressed='true'" : ".request.log' size='92274000'");
      if (java.util.Arrays.asList(selected).contains(date)) xml.append(" selected='true'");
      xml.append("/>");
    }
    return trends("", content("logs-trends", "ok", xml + summaries + "</request-trends>"));
  }

  /** The Trends view with the content given, and these HTTP parameters. */
  private static String trends(String parameters, String summary) throws Exception {
    String xml = "<root service='bzadmin-logs-trends' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/logs/trends.html'/><path context='/ctx' info='/bzadmin/logs/trends' extension='.html'/>"
        + "<http-parameters>" + parameters + "</http-parameters>"
        + "<berlioz version='0.14.4' mode='test'/></header>"
        + summary + "</root>";
    return OverlayXslt.transform(new StreamSource(new StringReader(xml)));
  }

  /** The Requests view of the analysis of {@link #REQUESTS}, selected. */
  private static String requestLog() throws Exception {
    return requests("<parameter name='id'>0123456789abcdef</parameter>", content("logs-requests", "ok", REQUESTS));
  }

  /** The Requests view with the listing and the analysis, and these HTTP parameters. */
  private static String requests(String parameters, String analysis) throws Exception {
    String xml = "<root service='bzadmin-logs-requests' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/logs/requests.html'/><path context='/ctx' info='/bzadmin/logs/requests' extension='.html'/>"
        + "<http-parameters>" + parameters + "</http-parameters>"
        + "<berlioz version='0.14.4' mode='test'/></header>"
        + content("logs-files", "ok", REQUEST_FILES) + analysis + "</root>";
    return OverlayXslt.transform(new StreamSource(new StringReader(xml)));
  }

  /** The Logs page with both of its generators. */
  private static String logsPage(String service, String view, String recent, String files) throws Exception {
    return transform(service, view, content("logs-files", "ok", files) + content("logs-recent", "ok", recent));
  }

  private static String content(String name, String status, String content) {
    return "<content generator='org.pageseeder.bzadmin.log.GetLogEntries' name='" + name + "' target='main' status='" + status + "'>"
        + content + "</content>";
  }

  private static String transform(String service, String view, String contents) throws Exception {
    String xml = "<root service='" + service + "' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/logs.html'/><path context='/ctx' info='/bzadmin/logs' extension='.html'/>"
        + "<http-parameters>" + (view.isEmpty() ? "" : "<parameter name='view'>" + view + "</parameter>") + "</http-parameters>"
        + "<berlioz version='0.14.4' mode='test'/></header>"
        + contents + "</root>";
    return OverlayXslt.transform(new StreamSource(new StringReader(xml)));
  }

}
