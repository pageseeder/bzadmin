package org.pageseeder.bzadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.StringReader;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.transform.stream.StreamSource;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.content.ContentStatus;

/**
 * The Application and System pages render the summaries of {@code GetApplicationSummary} and
 * {@code GetSystemSummary}, in fully configured and minimal hosts: optional absence is not an error.
 */
final class DiagnosticsXsltTest {

  @Test
  void summarisesAFullyConfiguredApplication() throws Exception {
    String html = page("bzadmin-application", "summary",
        "<application-summary mode='test'>"
        + "<component name='bzadmin' version='0.14.0-beta.1'/><component name='berlioz' version='0.14.4'/>"
        + "<component name='java' product='OpenJDK 64-Bit Server VM' vendor='Eclipse Adoptium' version='11.0.32+1'/>"
        + "<component name='xslt' product='SAXON' version='HE 12.10' vendor='Saxonica' xslt-version='3.0' factory='net.sf.saxon.TransformerFactoryImpl'/>"
        + "<component name='container' product='jetty/10.0.26' servlet-api='4.0'/>"
        + "<logging backend='logback' recent-events='true' log-files='backend'/>"
        + "<cache-provider id='ehcache2' label='EHCache 2.11.0.3.31' managers='2'/>"
        + "<cache-provider id='jcache' label='JCache' managers='1'/>"
        + "<access roles='true' fallback-login='true'/>"
        + "<status services='ready' configuration='ready' properties='12' xslt-cache='manual'/>"
        + "</application-summary>");
    assertTrue(html.contains("<dd class=\"key-metric-value\">test</dd>"), html);
    assertTrue(html.contains("<th>Berlioz administration</th>"), html);
    assertTrue(html.contains("0.14.0-beta.1"), html);
    assertTrue(html.contains("SAXON HE 12.10 (Saxonica) <span class=\"tag\">XSLT 3.0</span>"), html);
    assertTrue(html.contains("<span class=\"muted\">jetty/10.0.26</span> <span class=\"tag\">Servlet 4.0</span>"), html);
    assertTrue(html.contains("Recent event capture is available."), html);
    assertTrue(html.contains("2 managers detected."), html);
    assertTrue(html.contains("1 manager detected."), html);
    assertTrue(html.contains("Host access attribute, container roles, fallback login"), html);
    assertTrue(html.contains("12 properties"), html);
    assertFalse(html.contains("Unknown"), html);
    assertTrue(html.indexOf("id=\"application-metrics\"") < html.indexOf("Runtime components"), html);
    assertTrue(html.indexOf("Runtime components") < html.indexOf("Integrations"), html);
    assertTrue(html.contains("<summary>Technical details</summary>"), html);
    assertTrue(html.contains("Configured mechanisms do not identify which one authorised this request."), html);
    assertFalse(html.contains("Application status"), html);
    for (String metric : new String[]{"mode", "services", "configuration", "berlioz"}) {
      assertTrue(html.contains("popovertarget=\"application-info-" + metric + "\""), html);
      assertTrue(html.contains("id=\"application-info-" + metric + "\" class=\"info-popover\" popover=\"\""), html);
    }
    assertTrue(html.contains("<dd class=\"key-metric-value\">0.14.4</dd>"), html);
    assertEquals(2, html.split("name=\"ok\" class=\"metric-status-icon\" aria-hidden=\"true\"", -1).length - 1, html);
    assertFalse(html.contains("Last load"), html);
    assertFalse(html.contains(">XSLT cache</th>"), html);
  }

  @Test
  void summarisesAMinimalApplication() throws Exception {
    String html = page("bzadmin-application", "summary",
        "<application-summary mode='default'>"
        + "<component name='bzadmin'/><component name='berlioz' version='0.14.4'/>"
        + "<component name='java' version='11.0.32+1'/>"
        + "<logging backend='org.slf4j.helpers.NOPLoggerFactory' recent-events='false' log-files='property'/>"
        + "<access roles='false' fallback-login='false'/>"
        + "<status services='reload-failed' configuration='reload-failed' properties='0' xslt-cache='auto'/>"
        + "</application-summary>");
    assertTrue(html.contains("<tr data-component=\"bzadmin\"><th>Berlioz administration</th><td><span class=\"muted\" title=\"Not available\"><span role=\"img\" aria-label=\"Not available\">—</span></span></td>"), html);
    assertTrue(html.contains("Unknown: the container does not identify itself to Berlioz"), html);
    assertTrue(html.contains("None: Berlioz cannot create its transformer factory"), html);
    assertTrue(html.contains("This backend does not provide recent event capture."), html);
    assertTrue(html.contains("Log files may still be available."), html);
    assertTrue(html.contains("No cache provider detected"), html);
    assertTrue(html.contains("class=\"key-metric warning\"><dt>Services"), html);
    assertTrue(html.contains("class=\"key-metric warning\"><dt>Configuration"), html);
    assertEquals(2, html.split("name=\"warning\" class=\"metric-status-icon\" aria-hidden=\"true\"", -1).length - 1, html);
    assertTrue(html.contains("<p>Host access attribute.</p>"), html);
    assertTrue(html.contains("Berlioz keeps running the previous valid registry."), html);
    assertTrue(html.contains("The last reload failed: Berlioz keeps the last valid configuration."), html);
  }

  @Test
  void keepsPendingServicesAndMissingConfigurationNeutral() throws Exception {
    String html = page("bzadmin-application", "summary",
        "<application-summary mode='test'><status services='pending' configuration='none'/></application-summary>");
    assertFalse(html.contains("metric-status-icon"), html);
    assertFalse(html.contains("key-metric warning"), html);
    assertTrue(html.contains(">Pending</dd>"), html);
    assertTrue(html.contains(">No file</dd>"), html);
    assertTrue(html.contains("title=\"Not available\""), html);
  }

  /**
   * ListLibraries only lists the JARs in /WEB-INF/lib/: without any, the view explains why instead
   * of showing an empty table.
   */
  @Test
  void explainsAnEmptyListOfLibraries() throws Exception {
    String html = page("bzadmin-application", "libraries", "<libraries/>");
    assertTrue(html.contains("No library was found in <code>/WEB-INF/lib/</code>."), html);
    assertFalse(html.contains("libraries-table"), html);
  }

  /**
   * ListLibraries writes each manifest header as an {@code attribute} with its name and value: the
   * table shows the key headers, and the dialog of each library its whole manifest.
   */
  @Test
  void listsTheLibrariesWithTheirManifest() throws Exception {
    String html = page("bzadmin-application", "libraries",
        "<libraries>"
        + "<library file='saxon-he-12.10.jar' name='saxon-he' version='12.10'>"
        + "<attribute name='bundle-license' value='http://www.apache.org/licenses/LICENSE-2.0.txt'/>"
        + "<attribute name='implementation-title' value='Saxon-HE'/>"
        + "<attribute name='implementation-vendor' value='Saxonica'/>"
        + "<attribute name='implementation-version' value='12.10 build 7'/>"
        + "<attribute name='manifest-version' value='1.0'/>"
        + "</library>"
        + "<library file='activation.jar' name='activation'>"
        + "<attribute name='bundle-license' value='https://github.com/javaee/activation/blob/master/LICENSE.txt'/>"
        + "</library>"
        + "<library file='caffeine-3.1.8.jar' name='caffeine' version='3.1.8'>"
        + "<attribute name='automatic-module-name' value='com.github.benmanes.caffeine'/>"
        + "</library>"
        + "<library file='checker-qual-3.37.0.jar' name='checker-qual' version='3.37.0'>"
        + "<attribute name='automatic-module-name' value='org.checkerframework.checker.qual'/>"
        + "<attribute name='bundle-symbolicname' value='checker-qual'/>"
        + "</library>"
        + "<library file='plain.jar' name='plain'/>"
        + "</libraries>");
    assertTrue(html.contains("<td data-sort=\"Saxon-HE\">Saxon-HE<br><small class=\"library-file\">saxon-he-12.10.jar</small></td>"), html);
    assertTrue(html.contains("<abbr title=\"12.10 build 7\">12.10</abbr>"), html);
    assertFalse(html.contains("No library was found"), html);
    assertTrue(html.contains("<td>Saxonica</td>"), html);
    assertTrue(html.contains("<abbr title=\"http://www.apache.org/licenses/LICENSE-2.0.txt\">Apache-2.0</abbr>"), html);
    assertTrue(html.contains(">github.com</a>"), html);
    assertTrue(html.contains("<td data-sort=\"plain\">plain<br>"), html);
    // Without vendor, the namespace of the module name; without anything, an en dash
    assertTrue(html.contains(">github.com/benmanes</span></td>"), html);
    assertTrue(html.contains(">checkerframework.org</span></td>"), html);
    assertTrue(html.contains("<td>–</td>"), html);
    assertFalse(html.contains(">--<"), html);
    // The whole manifest, in the dialog the button opens
    Matcher button = Pattern.compile("class=\"button[^\"]*\" commandfor=\"(library-[^\"]+)\" command=\"show-modal\" aria-label=\"Show manifest of Saxon-HE\"").matcher(html);
    assertTrue(button.find(), html);
    assertTrue(html.contains("<dialog id=\"" + button.group(1) + "\" class=\"dialog library-dialog\" aria-labelledby=\"" + button.group(1) + "-title\">"), html);
    assertTrue(html.contains("<h2 id=\"" + button.group(1) + "-title\" class=\"dialog-title\">Saxon-HE "), html);
    // The shared dialog: header with a close button, scrolling body, footer with OK
    assertTrue(html.contains("<button class=\"dialog-close\" aria-label=\"Close\"><svg-icon name=\"close\"></svg-icon></button>"), html);
    assertTrue(html.contains("<div class=\"dialog-body\">"), html);
    assertTrue(html.contains("<footer class=\"dialog-footer\"><form method=\"dialog\"><button class=\"button\">OK</button></form></footer>"), html);
    assertTrue(html.contains("<td>implementation-title</td><td>Saxon-HE</td>"), html);
    assertTrue(html.contains("<td>manifest-version</td><td>1.0</td>"), html);
    assertTrue(html.contains("No manifest, or a manifest without main attributes."), html);
    assertFalse(html.contains("attribute-name"), html);
  }

  /** The CPU, threads and memory views of the same summary, each with its key metrics. */
  private static final String JVM_SUMMARY = "<system-summary processors='8'>"
        + "<runtime start='2026-10-23T01:02:03Z' uptime-ms='90061000' load-average='1.25'/>"
        + "<cpu process-load='0.021' system-load='0.15' process-time-ms='5230000'/>"
        + "<memory-area type='heap' init='1000' used='52428800' committed='268435456' max='4294967296'/>"
        + "<memory-area type='non-heap' used='61865984' committed='66650112'/>"
        + "<memory-pool name='G1 Eden Space' type='heap' used='23068672' committed='155189248' peak-used='23068672'/>"
        + "<memory-pool name='Metaspace' type='non-heap' used='40000000' committed='41000000'/>"
        + "<garbage-collector name='G1 Young Generation' collections='3' time-ms='1200' pools='G1 Eden Space,G1 Survivor Space'/>"
        + "<threads live='24' daemon='20' peak='26' started='40' new='0' runnable='6' blocked='1' waiting='10' timed-waiting='7' terminated='0' deadlocked='0'/>"
        + "</system-summary>";

  /** The key metrics of a page, as label, value and detail, without the info popovers. */
  private static String metrics(String html) {
    Matcher row = Pattern.compile("<dl class=\"key-metrics\"[^>]*>(.*?)</dl>", Pattern.DOTALL).matcher(html);
    assertTrue(row.find(), html);
    return row.group(1).replaceAll("<p id=\"system-info-[^\"]+\" class=\"info-popover\" popover=\"\">.*?</p>", "")
        .replaceAll(" <button type=\"button\" class=\"info-button[^>]*><svg-icon name=\"info-circle\"></svg-icon></button>", "")
        // Meter label associations are checked by OverlayXslt; keep value snapshots independent of IDs.
        .replaceAll("<span id=\"metric-label-[^\"]+\">([^<]+)</span>", "$1")
        .replaceAll(" aria-labelledby=\"metric-label-[^\"]+\"", "");
  }

  @Test
  void summarisesTheGeneratorStatisticsInKeyMetrics() throws Exception {
    String html = page("bzadmin-application", "statistics",
        "<statistics since='2026-10-27T10:00:00+11:00'>"
        + "<statistic generator='org.pageseeder.bzadmin.guard.berlioz.generator.GetGlobalConfig' count='12' avg-etag='10' avg-process='1500'>"
        + "<status ok='10' bad_request='2'/></statistic>"
        + "<statistic generator='org.example.SlowSearch' count='5' avg-etag='10' avg-process='250000'>"
        + "<status ok='3' internal_server_error='1' not_found='1'/></statistic>"
        + "</statistics>");
    assertTrue(html.contains("<dl class=\"key-metrics\" id=\"statistics-metrics\">"), html);
    assertTrue(html.contains("<dt>Generator calls</dt><dd class=\"key-metric-value\">17</dd><dd class=\"key-metric-detail\">by 2 generators</dd>"), html);
    // The average of all the calls, from the averages without totals: (12 × 1,500 + 5 × 250,000) / 17 µs
    assertTrue(html.contains("<div class=\"key-metric\"><dt>Average time</dt><dd class=\"key-metric-value\">74.6 ms</dd>"
        + "<dd class=\"key-metric-detail\">Process per call; ETag 0.0 ms</dd></div>"), html);
    assertFalse(html.contains("<dt>Server errors</dt>"), html);
    assertTrue(html.contains("<span id=\"statistics-since\">Since <time datetime=\"2026-10-27T10:00:00+11:00\" title=\"27 Oct 2026 at 10:00:00 +11:00\">27 Oct 10:00</time></span>"), html);
    assertTrue(html.contains("<dt>Slowest generator</dt><dd class=\"key-metric-value\">250.0 ms</dd><dd class=\"key-metric-detail\">On average: org.example.SlowSearch</dd>"), html);
    assertTrue(html.contains("<div class=\"key-metric warning\"><dt>Slow generators</dt><dd class=\"key-metric-value\">1</dd>"), html);
    // Zero values of the table are muted
    String zero = page("bzadmin-application", "statistics",
        "<statistics since='2026-10-27T10:00:00+11:00'>"
        + "<statistic generator='org.example.Fast' count='1' min-etag='0' max-etag='0' avg-etag='0' min-process='0' max-process='12' avg-process='12'>"
        + "<status ok='1'/></statistic>"
        + "</statistics>");
    assertTrue(zero.contains("<td class=\"muted\">0</td>"), zero);
    assertTrue(zero.contains("<td>12</td>"), zero);

    String empty = page("bzadmin-application", "statistics", "<statistics since='2026-10-27T10:00:00+11:00'/>");
    assertTrue(empty.contains("<dt>Slowest generator</dt><dd class=\"key-metric-value muted\" title=\"Not available\"><span role=\"img\" aria-label=\"Not available\">—</span></dd>"), empty);
    assertTrue(empty.contains("<dt>Average time</dt><dd class=\"key-metric-value muted\" title=\"Not available\">"), empty);

    // The totals of Berlioz when it reports them: (9,000 + 3,000) / 4 µs
    String totals = page("bzadmin-application", "statistics", "<statistics>"
        + "<statistic generator='org.example.A' count='3' avg-etag='100' avg-process='2999' total-etag='300' total-process='9000'/>"
        + "<statistic generator='org.example.B' count='1' avg-etag='500' avg-process='3000' total-etag='500' total-process='3000'/>"
        + "</statistics>");
    assertTrue(totals.contains("<dd class=\"key-metric-value\">3.0 ms</dd><dd class=\"key-metric-detail\">Process per call; ETag 0.2 ms</dd>"), totals);
    assertFalse(totals.contains("statistics-since"), totals);
  }

  @Test
  void showsTheShareOfTimeOfEachGenerator() throws Exception {
    // A fast generator called often takes more time than the slowest; totals when reported, else averages times calls
    String times = "<statistics>"
        + "<statistic generator='org.example.web.Often' count='1000' avg-etag='100' avg-process='650' total-etag='100000' total-process='650000'/>"
        + "<statistic generator='org.example.app.Slow' count='1' avg-etag='0' avg-process='249900'/>"
        + "<statistic generator='org.example.app.Tiny' count='1' avg-etag='0' avg-process='100'/>"
        + "<statistic generator='org.example.app.Zero' count='1' avg-etag='0' avg-process='0'/>"
        + "</statistics>";
    String html = statistics(times, "performance");
    assertTrue(html.contains("<th class=\"time-share number\">Share</th>"), html);
    assertTrue(html.contains("<td class=\"time-share\" data-sort=\"750000\"><span title=\"Total: 750.0 ms\">75.0%</span>"
        + "<svg class=\"share-bar\" viewBox=\"0 0 100 1\" preserveAspectRatio=\"none\" aria-hidden=\"true\"><rect width=\"75.0\" height=\"1\"></rect></svg></td>"), html);
    assertTrue(html.contains("data-sort=\"249900\"><span title=\"Total: 249.9 ms\">25.0%</span>"), html);
    assertTrue(html.contains("data-sort=\"100\"><span title=\"Total: 0.1 ms\">&lt;0.1%</span>"), html);
    assertTrue(html.contains("<td class=\"time-share muted\" data-sort=\"0\"><span title=\"Total: 0.0 ms\">0.0%</span></td>"), html);
    assertTrue(html.contains("<td class=\"time-share\">100.0%</td>"), html);

    // Still of every generator when filtered; the total is the share of the package
    String app = statistics(times, "performance", "org.example.app");
    assertTrue(app.contains("<span title=\"Total: 249.9 ms\">25.0%</span>"), app);
    assertFalse(app.contains("75.0%"), app);
    assertTrue(app.contains("<td class=\"time-share\">25.0%</td>"), app);

    // No time measured, or no generator
    assertTrue(statistics("<statistics/>", "performance").contains("<td class=\"time-share\">—</td>"));
    assertFalse(statistics(times, "status-codes").contains("time-share"));
  }

  @Test
  void showsOnlyTheTimeWhenTheStatisticsStartedToday() throws Exception {
    OffsetDateTime since = OffsetDateTime.now().withSecond(0).withNano(0);
    String html = page("bzadmin-application", "statistics", "<statistics since='" + since.format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX")) + "'/>");
    assertTrue(html.contains(">" + since.format(DateTimeFormatter.ofPattern("HH:mm")) + "</time></span>"), html);
  }

  /** Statuses that the table did not show when it listed seven of them. */
  private static final String STATUSES = "<statistics since='2026-10-27T10:00:00+11:00'>"
      + "<statistic generator='org.example.Api' count='9' avg-etag='10' avg-process='1500'>"
      + "<status ok='3' created='1' found='1' forbidden='1' not_implemented='1' gateway_timeout='2'/></statistic>"
      + "<statistic generator='org.example.Page' count='4' avg-etag='10' avg-process='1500'>"
      + "<status ok='3' forbidden='1'/></statistic>"
      + "</statistics>";

  @Test
  void countsEveryStatusInItsClass() throws Exception {
    String html = statistics(STATUSES, "performance");
    assertTrue(html.contains("<h2>Generator performance</h2>"), html);
    assertTrue(html.contains("<dt>Slowest generator</dt>"), html);
    assertFalse(html.contains("Generators with errors"), html);
    assertTrue(html.contains("<dt>Average time</dt><dd class=\"key-metric-value\">1.5 ms</dd>"), html);
    assertTrue(html.contains("data-columns=\"performance\""), html);
    // The times, in microseconds as before, the classes, then the calls
    assertTrue(html.contains("<th colspan=\"3\">ETag (µs)</th>"), html);
    assertTrue(html.contains("<th colspan=\"3\">Process (µs)</th>"), html);
    assertTrue(html.contains("<th class=\"status-share\">By class</th><th class=\"calls number\">Calls</th></tr>"), html);
    // The explanation is on the group heading, with the colour of each class
    assertTrue(html.contains("<th class=\"status-share\">Status <button type=\"button\" class=\"info-button link-button\" popovertarget=\"statistics-info-status\""), html);
    assertTrue(html.contains("<span class=\"status-key status-5xx\"></span>5xx Server error</span>"), html);
    // A row with server errors other than 500 is highlighted; the classes are in order, those without any call left out
    assertTrue(html.contains("<td class=\"status-share mark\" data-sort=\"3333340111112\"><button type=\"button\" class=\"status-button\" popovertarget=\"statistics-statuses\" data-label=\"org.example.Api\" data-statuses=\"200 OK=3,201 Created=1,302 Found=1,403 Forbidden=1,501 Not Implemented=1,504 Gateway Timeout=2\"><span class=\"status-error-rate\">44.4% errors</span>"
        + "<span class=\"status-bar\" role=\"img\" aria-label=\"2xx: 4, 3xx: 1, 4xx: 1, 5xx: 3\" title=\"2xx: 4, 3xx: 1, 4xx: 1, 5xx: 3\">"
        + "<svg viewBox=\"0 0 99.9 1\" preserveAspectRatio=\"none\" aria-hidden=\"true\">"
        + "<rect class=\"status-2xx\" x=\"0.0\" width=\"44.4\" height=\"1\"></rect><rect class=\"status-3xx\" x=\"44.4\" width=\"11.1\" height=\"1\"></rect>"
        + "<rect class=\"status-4xx\" x=\"55.5\" width=\"11.1\" height=\"1\"></rect><rect class=\"status-5xx\" x=\"66.6\" width=\"33.3\" height=\"1\"></rect>"
        + "</svg></span><span class=\"visually-hidden\">Status codes of org.example.Api</span></button></td><td class=\"calls\">9</td>"), html);
    assertTrue(html.contains("<td class=\"status-share\" data-sort=\"250000\"><button type=\"button\" class=\"status-button\" popovertarget=\"statistics-statuses\" data-label=\"org.example.Page\" data-statuses=\"200 OK=3,403 Forbidden=1\"><span class=\"status-error-rate\">25.0% errors</span><span class=\"status-bar\" role=\"img\" aria-label=\"2xx: 3, 4xx: 1\""), html);
    assertEquals(1, html.split("<tr class=\"warn\">", -1).length - 1, html);
    // The totals of each class and all the calls
    assertTrue(html.contains("<td class=\"status-share\"><button type=\"button\" class=\"status-button\" popovertarget=\"statistics-statuses\" data-label=\"all generators\" data-statuses=\"200 OK=6,201 Created=1,302 Found=1,403 Forbidden=2,501 Not Implemented=1,504 Gateway Timeout=2\"><span class=\"status-error-rate\">38.5% errors</span><span class=\"status-bar\" role=\"img\" aria-label=\"2xx: 7, 3xx: 1, 4xx: 2, 5xx: 3\""), html);
    assertTrue(html.contains("<td class=\"calls\">13</td>"), html);
    assertTrue(html.contains("data-href=\"/ctx/bzadmin/application/statistics.html\" id=\"refresh-statistics\""), html);
  }

  @Test
  void listsTheStatusCodesByClassWithTheirTotal() throws Exception {
    String html = statistics(STATUSES, "status-codes");
    assertTrue(html.contains("<h2>Generator status codes</h2>"), html);
    assertTrue(html.contains("data-href=\"/ctx/bzadmin/application/statistics.html?view=status-codes\" id=\"refresh-statistics\""), html);
    // The likely codes, the codes returned, each class with its total, then the calls
    assertTrue(html.contains("data-columns=\"status-codes 200 201 301 302 400 403 404 500 501 504\""), html);
    assertTrue(html.contains("<tr><th></th><th colspan=\"3\" class=\"status-class\">Success</th>"
        + "<th colspan=\"3\" class=\"status-class\">Redirection</th><th colspan=\"4\" class=\"status-class\">Client error</th>"
        + "<th colspan=\"4\" class=\"status-class\">Server error</th><th></th></tr>"), html);
    assertTrue(html.contains("<th>Generator</th><th class=\"status number\"><abbr title=\"OK\">200</abbr></th>"
        + "<th class=\"status number\"><abbr title=\"Created\">201</abbr></th>"
        + "<th class=\"status total number\"><abbr title=\"All success codes\">2xx</abbr></th>"
        + "<th class=\"status number\"><abbr title=\"Moved Permanently\">301</abbr></th>"), html);
    assertTrue(html.contains("<th class=\"status number\"><abbr title=\"Gateway Timeout\">504</abbr></th>"
        + "<th class=\"status total number\"><abbr title=\"All server error codes\">5xx</abbr></th><th class=\"calls number\">Calls</th></tr>"), html);
    assertFalse(html.contains("Etag"), html);
    assertTrue(html.contains("<td class=\"status\">3</td><td class=\"status\">1</td><td class=\"status total\">4</td>"
        + "<td class=\"status\"></td><td class=\"status\">1</td><td class=\"status total\">1</td>"
        + "<td class=\"status\"></td><td class=\"status\">1</td><td class=\"status\"></td><td class=\"status total\">1</td>"
        + "<td class=\"status\"></td><td class=\"status mark\">1</td><td class=\"status mark\">2</td><td class=\"status total mark\">3</td>"
        + "<td class=\"calls\">9</td>"), html);
    assertTrue(html.contains("<td class=\"status\">6</td><td class=\"status\">1</td><td class=\"status total\">7</td>"
        + "<td class=\"status muted\">0</td><td class=\"status\">1</td><td class=\"status total\">1</td>"
        + "<td class=\"status muted\">0</td><td class=\"status\">2</td><td class=\"status muted\">0</td><td class=\"status total\">2</td>"
        + "<td class=\"status muted\">0</td><td class=\"status server_error\">1</td><td class=\"status server_error\">2</td>"
        + "<td class=\"status total server_error\">3</td><td class=\"calls\">13</td>"), html);
    // A total is shown even when zero
    assertTrue(html.contains("<td class=\"status\">3</td><td class=\"status\"></td><td class=\"status total\">3</td>"
        + "<td class=\"status\"></td><td class=\"status\"></td><td class=\"status total muted\">0</td>"
        + "<td class=\"status\"></td><td class=\"status\">1</td><td class=\"status\"></td><td class=\"status total\">1</td>"
        + "<td class=\"status\"></td><td class=\"status\"></td><td class=\"status\"></td><td class=\"status total muted\">0</td>"
        + "<td class=\"calls\">4</td>"), html);
    // The key metrics of the status codes: the errors of each class, and the generators returning them
    assertEquals(""
        + "<div class=\"key-metric\"><dt>Generator calls</dt><dd class=\"key-metric-value\">13</dd><dd class=\"key-metric-detail\">by 2 generators</dd></div>"
        + "<div class=\"key-metric\"><dt>Client errors</dt><dd class=\"key-metric-value\">2</dd><dd class=\"key-metric-detail\">15.4% of calls, mostly 403 Forbidden</dd></div>"
        + "<div class=\"key-metric warning\"><dt>Server errors</dt><dd class=\"key-metric-value\">3</dd><dd class=\"key-metric-detail\">23.1% of calls, mostly 504 Gateway Timeout</dd></div>"
        + "<div class=\"key-metric\"><dt>Generators with errors</dt><dd class=\"key-metric-value\">2</dd><dd class=\"key-metric-detail\">Highest rate: org.example.Api (44.4%)</dd></div>",
        metrics(html));
    // Without any status: the likely codes and the totals of every class
    String empty = statistics("<statistics since='2026-10-27T10:00:00+11:00'/>", "status-codes");
    assertTrue(empty.contains("data-columns=\"status-codes 200 301 302 400 404 500\""), empty);
    assertTrue(empty.contains("<th colspan=\"2\" class=\"status-class\">Success</th>"), empty);
    assertTrue(empty.contains("<th colspan=\"3\" class=\"status-class\">Client error</th>"), empty);
    assertEquals(""
        + "<div class=\"key-metric\"><dt>Generator calls</dt><dd class=\"key-metric-value muted\">0</dd><dd class=\"key-metric-detail\">by 0 generators</dd></div>"
        + "<div class=\"key-metric\"><dt>Client errors</dt><dd class=\"key-metric-value muted\">0</dd></div>"
        + "<div class=\"key-metric\"><dt>Server errors</dt><dd class=\"key-metric-value muted\">0</dd></div>"
        + "<div class=\"key-metric\"><dt>Generators with errors</dt><dd class=\"key-metric-value muted\">0</dd><dd class=\"key-metric-detail\">Client or server errors</dd></div>",
        metrics(empty));
    // No errors: their share only
    String ok = statistics("<statistics><statistic generator='org.example.Ok' count='4'><status ok='4'/></statistic></statistics>", "status-codes");
    assertTrue(ok.contains("<dt>Client errors</dt><dd class=\"key-metric-value muted\">0</dd><dd class=\"key-metric-detail\">0.0% of calls</dd>"), ok);
    assertFalse(ok.contains("Slowest generator"), ok);
  }

  @Test
  void showsTheStatisticsInTwoViews() throws Exception {
    String summary = "<application-summary mode='test'/>";
    String performance = page("bzadmin-application", "summary", summary, "performance");
    assertTrue(performance.contains("href=\"/ctx/bzadmin/x.html?view=performance\" class=\"choice active\" aria-current=\"page\">Performance</a>"), performance);
    assertTrue(performance.contains("href=\"/ctx/bzadmin/x.html?view=status-codes\" class=\"choice\">Status codes</a>"), performance);
    assertFalse(performance.contains(">Statistics</a>"), performance);
    String codes = page("bzadmin-application", "summary", summary, "status-codes");
    assertTrue(codes.contains("class=\"choice active\" aria-current=\"page\">Status codes</a>"), codes);
    // The view before it was split
    String statistics = page("bzadmin-application", "summary", summary, "statistics");
    assertTrue(statistics.contains("class=\"choice active\" aria-current=\"page\">Performance</a>"), statistics);
    assertTrue(page("bzadmin-application", "summary", summary).contains("class=\"choice active\" aria-current=\"page\">Overview</a>"));
  }

  /** Every status that Berlioz can count has a code and a class. */
  @Test
  void knowsEveryContentStatus() throws Exception {
    StringBuilder status = new StringBuilder("<status");
    for (ContentStatus value : ContentStatus.values()) {
      status.append(' ').append(value.name().toLowerCase(Locale.ROOT)).append("='1'");
    }
    status.append("/>");
    String content = "<statistics since='2026-10-27T10:00:00+11:00'>"
        + "<statistic generator='org.example.All' count='" + ContentStatus.values().length + "'>" + status + "</statistic></statistics>";
    String html = statistics(content, "status-codes");
    for (ContentStatus value : ContentStatus.values()) {
      assertTrue(html.contains("\">" + value.code() + "</abbr></th>"), value.name());
    }
    // Each status in exactly one class: the classes add up to the calls
    String performance = statistics(content, "performance");
    int[] classes = new int[6];
    for (ContentStatus value : ContentStatus.values()) classes[value.code() / 100]++;
    assertTrue(performance.contains("aria-label=\"2xx: " + classes[2] + ", 3xx: " + classes[3] + ", 4xx: " + classes[4]
        + ", 5xx: " + classes[5] + "\""), performance);
  }

  @Test
  void showsADonutOfEachClassOfStatus() throws Exception {
    String html = statistics(STATUSES, "status-codes");
    // All the classes, then the codes of each class, the most common first
    assertTrue(html.contains("<donut-chart values=\"7,1,2,3\" labels=\"2xx Success,3xx Redirection,4xx Client error,5xx Server error\" center=\"13\" center-label=\"calls\""), html);
    assertTrue(html.contains("<li class=\"status-donut status-shades status-class-2xx\"><donut-chart values=\"6,1\" labels=\"200 OK,201 Created\" center=\"7\""), html);
    assertTrue(html.contains("<donut-chart values=\"2,1\" labels=\"504 Gateway Timeout,501 Not Implemented\" center=\"3\""), html);
    assertTrue(html.contains("<h4>5xx Server error</h4><p><span class=\"visually-hidden\">3 calls, </span>23.1% of calls</p>"), html);
    assertTrue(html.contains("<span class=\"status-key shade-1\"></span><span class=\"status-donut-code\">504 Gateway Timeout</span> <span class=\"status-donut-count\">2</span>"), html);
    // Only the rows of the selected package; the classes without any call are empty rings
    String filtered = statistics(PACKAGES, "status-codes", "org.example.none");
    assertEquals(5, filtered.split("is-empty\"><donut-chart values=\"", -1).length - 1, filtered);
    assertTrue(filtered.contains("center=\"0\" center-label=\"calls\" empty-ring=\"\""), filtered);
    // In the status codes view only, which has no popover
    assertFalse(html.contains("id=\"statistics-statuses\""), html);
    String performance = statistics(STATUSES, "performance");
    assertFalse(performance.contains("statistics-status-overview"), performance);
    assertEquals(1, performance.split("id=\"statistics-statuses\"", -1).length - 1, performance);
  }

  @Test
  void groupsTheLeastCommonCodesOfAClass() throws Exception {
    String html = statistics("<statistics><statistic generator='org.example.Many' count='100000'>"
        + "<status ok='99972' bad_request='7' unauthorized='6' forbidden='5' not_found='4' conflict='3' gone='2' locked='1'/></statistic></statistics>", "status-codes");
    assertTrue(html.contains("<donut-chart values=\"7,6,5,4,3,3\" labels=\"400 Bad Request,401 Unauthorized,403 Forbidden,404 Not Found,409 Conflict,Other codes\" center=\"28\""), html);
    // Few errors are not rounded away, nor the share of the others to all
    assertTrue(html.contains("</span>0.03% of calls</p>"), html);
    assertTrue(html.contains("</span>&gt;99.9% of calls</p>"), html);
  }

  @Test
  void keepsRareErrorsVisibleInTheStatusBar() throws Exception {
    String html = statistics("<statistics><statistic generator='org.example.Busy' count='1000000'>"
        + "<status ok='999999' bad_gateway='1'/></statistic>"
        + "<statistic generator='org.example.Never' count='0'><status/></statistic></statistics>", "performance");
    // At least 6% wide, and before the client errors when sorted
    assertTrue(html.contains("data-sort=\"10000000\"><button type=\"button\" class=\"status-button\" popovertarget=\"statistics-statuses\" data-label=\"org.example.Busy\" data-statuses=\"200 OK=999999,502 Bad Gateway=1\"><span class=\"status-error-rate\">&lt;0.01% errors</span><span class=\"status-bar\" role=\"img\" aria-label=\"2xx: 999,999, 5xx: 1\""), html);
    assertTrue(html.contains("<svg viewBox=\"0 0 106.0 1\""), html);
    assertTrue(html.contains("<rect class=\"status-5xx\" x=\"100.0\" width=\"6.0\" height=\"1\"></rect>"), html);
    // No bar without any status
    assertTrue(html.contains("<td class=\"status-share\" data-sort=\"\"></td>"), html);
  }

  private static final String PACKAGES = "<statistics since='2026-10-27T10:00:00+11:00'>"
      + "<statistic generator='org.example.web.Api' count='9' avg-etag='10' avg-process='1500'>"
      + "<status ok='3' created='1' found='1' forbidden='1' not_implemented='1' gateway_timeout='2'/></statistic>"
      + "<statistic generator='org.example.web.Page' count='4' avg-etag='10' avg-process='1500'>"
      + "<status ok='3' forbidden='1'/></statistic>"
      + "<statistic generator='org.pageseeder.bzadmin.guard.berlioz.generator.GetGlobalConfig' count='6' avg-etag='10' avg-process='200000'>"
      + "<status ok='5' not_found='1'/></statistic>"
      + "<statistic generator='au.com.example.app.Search' count='2' avg-etag='10' avg-process='1500'>"
      + "<status ok='2'/></statistic>"
      + "</statistics>";

  @Test
  void filtersTheRowsByPackageAndKeepsTheKeyMetricsApplicationWide() throws Exception {
    String all = statistics(PACKAGES, "status-codes");
    assertTrue(all.contains("<div class=\"panel\"><form id=\"statistics-filter\" class=\"statistics-filter\" method=\"get\" action=\"/ctx/bzadmin/application.html\">"
        + "<input type=\"hidden\" name=\"view\" value=\"status-codes\">"), all);
    // The packages as shown and the packages above them, except domain suffixes (au, au.com, org), sorted,
    // with their number of generators, subpackages included
    assertTrue(all.contains("<option value=\"\">All packages</option>"
        + "<option value=\"au.com.example\">au.com.example (1)</option>"
        + "<option value=\"au.com.example.app\">au.com.example.app (1)</option>"
        + "<option value=\"org.example\">org.example (2)</option>"
        + "<option value=\"org.example.web\">org.example.web (2)</option>"
        + "<option value=\"org.pageseeder\">org.pageseeder (1)</option>"
        + "<option value=\"org.pageseeder.berlioz\">org.pageseeder.berlioz (1)</option>"
        + "<option value=\"org.pageseeder.berlioz.generator\">org.pageseeder.berlioz.generator (1)</option></select>"
        + "<button type=\"submit\" class=\"button hollow\">Filter"), all);
    assertTrue(all.contains("<span id=\"statistics-scope\" class=\"statistics-scope\" role=\"status\" hidden></span></form></div>"), all);
    assertTrue(all.contains("<td class=\"calls\">21</td>"), all);

    String web = statistics(PACKAGES, "status-codes", "org.example.web");
    assertTrue(web.contains("<option value=\"org.example.web\" selected>org.example.web (2)</option>"), web);
    assertTrue(web.contains("data-href=\"/ctx/bzadmin/application/statistics.html?view=status-codes&amp;package=org.example.web\" id=\"refresh-statistics\""), web);
    // In the filter panel, not above the key metrics
    assertTrue(web.contains("</button><span id=\"statistics-scope\" class=\"statistics-scope\" role=\"status\">"
        + "Showing 2 of 4 generators. Key metrics include all.</span></form></div>"), web);
    // The key metrics count every generator
    assertTrue(metrics(web).startsWith("<div class=\"key-metric\"><dt>Generator calls</dt><dd class=\"key-metric-value\">21</dd>"
        + "<dd class=\"key-metric-detail\">by 4 generators</dd></div>"), web);
    assertTrue(web.contains("<dt>Generators with errors</dt><dd class=\"key-metric-value\">3</dd>"), web);
    // The rows, the totals and the columns of the package only
    assertFalse(web.contains("GetGlobalConfig</button>"), web);
    assertFalse(web.contains("au.com.example.app.Search</span>"), web);
    assertTrue(web.contains("data-columns=\"status-codes 200 201 301 302 400 403 404 500 501 504\""), web);
    assertTrue(web.contains("<td class=\"calls\">13</td>"), web);
    assertFalse(web.contains("<td class=\"calls\">21</td>"), web);

    // A package above: its subpackages included
    String pageseeder = statistics(PACKAGES, "performance", "org.pageseeder");
    assertTrue(pageseeder.contains("<input type=\"hidden\" name=\"view\" value=\"performance\">"), pageseeder);
    assertTrue(pageseeder.contains("data-href=\"/ctx/bzadmin/application/statistics.html?package=org.pageseeder\""), pageseeder);
    assertTrue(pageseeder.contains("Showing 1 of 4 generators. Key metrics include all."), pageseeder);
    assertTrue(pageseeder.contains("<dt>Slow generators</dt><dd class=\"key-metric-value\">1</dd>"), pageseeder);
    assertTrue(pageseeder.contains("GetGlobalConfig</button>"), pageseeder);
    assertTrue(pageseeder.contains("<td class=\"calls\">6</td></tr></tfoot>"), pageseeder);
    // Not a package that only starts with the same letters
    assertTrue(statistics(PACKAGES, "performance", "org.page").contains("Showing 0 of 4 generators."));

    // A package without generators, after a reset: still selected, without rows
    String gone = statistics("<statistics since='2026-10-27T10:00:00+11:00'/>", "performance", "org.example.web");
    assertTrue(gone.contains("<option value=\"org.example.web\" selected>org.example.web (0)</option>"), gone);
    assertTrue(gone.contains("Showing 0 of 0 generators. Key metrics include all."), gone);
  }

  /** The generator statistics, on their own, in the given view. */
  private static String statistics(String content, String view) throws Exception {
    return statistics(content, view, null);
  }

  /** The generator statistics, on their own, in the given view, filtered by package unless {@code null}. */
  private static String statistics(String content, String view, @Nullable String pkg) throws Exception {
    String xml = "<root service='bzadmin-application-statistics' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/application/statistics.html'/><path context='/ctx' info='/bzadmin/application/statistics' extension='.html'/>"
        + "<http-parameters><parameter name='view'>" + view + "</parameter>"
        + (pkg == null ? "" : "<parameter name='package'>" + pkg + "</parameter>") + "</http-parameters>"
        + "<berlioz version='0.14.6' mode='test'/></header>"
        + "<content generator='org.pageseeder.bzadmin.X' name='statistics' target='main' status='ok'>"
        + content + "</content></root>";
    return OverlayXslt.transform(new StreamSource(new StringReader(xml)));
  }

  @Test
  void showsTheCpuByDefault() throws Exception {
    String html = page("bzadmin-system", "system-summary", startedAgo(JVM_SUMMARY, 90061));
    assertTrue(html.contains("class=\"choice active\" aria-current=\"page\">CPU</a>"), html);
    assertTrue(html.contains("href=\"/ctx/bzadmin/x.html?view=threads\" class=\"choice\">Threads</a>"), html);
    assertFalse(html.contains("Overview"), html);
    assertEquals(""
        + "<div class=\"key-metric\" id=\"metric-cpu\"><dt>Process CPU</dt><dd class=\"key-metric-value\">2.1%</dd>"
        + "<dd class=\"key-metric-meter\"><meter min=\"0\" max=\"1\" high=\"0.8\" optimum=\"0\" value=\"0.021\"></meter></dd><dd class=\"key-metric-detail\">Machine 15.0%</dd></div>"
        + "<div class=\"key-metric\" id=\"metric-load-average\"><dt>Load average</dt><dd class=\"key-metric-value\">1.25</dd>"
        + "<dd class=\"key-metric-meter\"><meter min=\"0\" max=\"8\" high=\"6.4\" optimum=\"0\" value=\"1.25\"></meter></dd><dd class=\"key-metric-detail\">8 processors</dd></div>"
        + "<div class=\"key-metric\" id=\"metric-cpu-time\"><dt>CPU time</dt><dd class=\"key-metric-value\">1h 27min</dd><dd class=\"key-metric-detail\">Average 0.7% since start</dd></div>"
        + "<div class=\"key-metric\" id=\"metric-gc-time\"><dt>GC time</dt><dd class=\"key-metric-value\">0.0%</dd><dd class=\"key-metric-detail\">3 collections, 1,200 ms</dd></div>", metrics(html));
    // Each metric with its explanation
    for (String name : new String[]{"cpu-process", "load-average", "cpu-process-time", "gc-time"}) {
      assertTrue(html.contains("<p id=\"system-info-" + name + "\" class=\"info-popover\" popover=\"\">"), name);
    }
    assertTrue(Pattern.compile("<span class=\"uptime\">JVM up <time datetime=\"PT9006[12]S\"><span aria-hidden=\"true\">1d 1h</span><span class=\"visually-hidden\">1 day, 1 hour</span></time></span>").matcher(html).find(), html);
    assertFalse(html.contains("system-info-uptime"), html);
    assertFalse(html.contains("title=\"Started"), html);
    assertTrue(html.contains("data-href=\"/ctx/bzadmin/x.html?view=cpu\" id=\"refresh-metrics\""), html);
    // No table repeating the metrics, the live chart
    assertFalse(html.contains("cpu-table"), html);
    assertTrue(html.contains("id=\"cpu-live\""), html);
    assertTrue(html.contains("data-href=\"/ctx/bzadmin/api/system/cpu.xml\""), html);
    assertTrue(html.contains("<line-chart series=\"3\""), html);
    assertTrue(html.contains("aria-details=\"cpu-current-values\" aria-describedby=\"cpu-history\""), html);
    assertTrue(html.contains("<p id=\"cpu-history\" class=\"chart-history\">0 samples</p>"), html);
    assertTrue(html.contains("data-history=\"min\""), html);
    assertTrue(html.contains("data-history=\"max\""), html);
    assertFalse(html.contains("See <a href=\"#cpu-current-values"), html);
    assertFalse(html.contains("chart-history-details"), html);
    assertFalse(html.contains("id=\"threads-details\""), html);
    assertTrue(page("bzadmin-system", "system-summary", JVM_SUMMARY, "cpu").contains("class=\"choice active\" aria-current=\"page\">CPU</a>"));
  }

  @Test
  void expandsCompactUptimeUnits() throws Exception {
    String[][] cases = {
        {"0", "PT0S", "0 seconds", "0s"},
        {"999", "PT0S", "0 seconds", "0s"},
        {"61000", "PT61S", "1 minute, 1 second", "1min 1s"},
        {"7200000", "PT7200S", "2 hours, 0 minutes", "2h 0min"},
        {"172800000", "PT172800S", "2 days, 0 hours", "2d 0h"}
    };
    for (String[] sample : cases) {
      // Without a start time, the uptime of the JVM is shown
      String html = page("bzadmin-system", "system-summary",
          JVM_SUMMARY.replace("start='2026-10-23T01:02:03Z' ", "").replace("uptime-ms='90061000'", "uptime-ms='" + sample[0] + "'"));
      assertTrue(html.contains("<time datetime=\"" + sample[1] + "\"><span aria-hidden=\"true\">" + sample[3] + "</span><span class=\"visually-hidden\">" + sample[2] + "</span></time>"), html);
    }
  }

  @Test
  void showsTheUptimeByTheWallClockAsTheOtherPages() throws Exception {
    // The JVM's uptime does not advance while the machine sleeps: started 4 hours ago, up 1 hour by the JVM
    String slept = startedAgo(JVM_SUMMARY, 4 * 3600).replace("uptime-ms='90061000'", "uptime-ms='3600000'");
    String html = page("bzadmin-system", "system-summary", slept);
    assertTrue(html.contains("<span aria-hidden=\"true\">4h 0min</span>"), html);
    // The averages stay over the JVM's uptime: 5,230 s of CPU over 1 hour on 8 processors
    assertTrue(html.contains("Average 18.2% since start"), html);
    // A start in the future (the clock changed) falls back to the JVM's uptime
    String future = JVM_SUMMARY.replace("2026-10-23T01:02:03Z", Instant.now().plusSeconds(3600).toString());
    assertTrue(page("bzadmin-system", "system-summary", future).contains("<span aria-hidden=\"true\">1d 1h</span>"));
  }

  /** The summary, with a JVM started the given number of seconds ago. */
  private static String startedAgo(String summary, long seconds) {
    return summary.replace("2026-10-23T01:02:03Z", Instant.now().minusSeconds(seconds).toString());
  }

  @Test
  void showsTheThreadsOfTheJvm() throws Exception {
    String html = page("bzadmin-system", "system-summary", JVM_SUMMARY, "threads");
    assertTrue(html.contains("class=\"choice active\" aria-current=\"page\">Threads</a>"), html);
    assertEquals(""
        + "<div class=\"key-metric\"><dt>Live</dt><dd class=\"key-metric-value\">24</dd><dd class=\"key-metric-detail\">20 daemon</dd></div>"
        + "<div class=\"key-metric\"><dt>Peak</dt><dd class=\"key-metric-value\">26</dd><dd class=\"key-metric-detail\">40 started since start</dd></div>"
        + "<div class=\"key-metric warning\"><dt>Blocked</dt><dd class=\"key-metric-value\">1</dd><dd class=\"key-metric-detail\">of 24 live</dd></div>"
        + "<div class=\"key-metric\"><dt>Deadlocked</dt><dd class=\"key-metric-value muted\">0</dd></div>", metrics(html));
    // Read again by the Refresh button of the threads, the only one of the view, to the right of the uptime like in the other views
    assertTrue(html.contains("<section class=\"system-metrics\" id=\"system-metrics\" data-href=\"/ctx/bzadmin/x.html?view=threads\">"), html);
    assertTrue(html.contains("<button type=\"button\" data-href=\"/ctx/bzadmin/system/threads.html\" id=\"refresh-threads\" class=\"button hollow\">"), html);
    assertTrue(html.indexOf("id=\"metrics-read-at\"") < html.indexOf("id=\"refresh-threads\""), html);
    assertTrue(html.indexOf("id=\"refresh-threads\"") < html.indexOf("Show threads"), html);
    assertFalse(html.contains("id=\"refresh-metrics\""), html);
    // The states come with the list
    assertFalse(html.contains("class=\"thread-states\""), html);
    assertFalse(html.contains("threads-summary-table"), html);
    // The list, loaded by the page
    assertTrue(Pattern.compile("data-href=\"/ctx/bzadmin/system/threads.html\" class=\"button[^\"]*\"><svg-icon name=\"eye\"></svg-icon> Show threads</button>").matcher(html).find(), html);
    assertFalse(html.contains("threads-table"), html);
    assertFalse(html.contains("id=\"cpu-live\""), html);
    String deadlocked = page("bzadmin-system", "system-summary", JVM_SUMMARY.replace("deadlocked='0'", "deadlocked='2'"), "threads");
    assertTrue(metrics(deadlocked).contains("<div class=\"key-metric warning\"><dt>Deadlocked</dt><dd class=\"key-metric-value\">2</dd><dd class=\"key-metric-detail\">Marked in the thread list</dd></div>"), deadlocked);
  }

  @Test
  void describesTheLiveMemoryHistory() throws Exception {
    String live = page("bzadmin-system", "runtime", "<memory free='100' total='200' max='1000'/>", "memory");
    assertTrue(live.contains("aria-details=\"memory-current-values\" aria-describedby=\"memory-history\""), live);
    assertTrue(live.contains("<p id=\"memory-history\" class=\"chart-history\">0 samples</p>"), live);
    assertTrue(live.contains("data-history=\"min\""), live);
    assertTrue(live.contains("data-history=\"max\""), live);
    assertFalse(live.contains("See <a href=\"#memory-current-values"), live);
    assertFalse(live.contains("chart-history-details"), live);
  }

  @Test
  void showsTheMemoryOfTheJvm() throws Exception {
    String html = page("bzadmin-system", "system-summary", JVM_SUMMARY, "memory");
    assertTrue(html.contains("class=\"choice active\" aria-current=\"page\">Memory</a>"), html);
    assertTrue(html.contains("<th class=\"number\">Max</th><th class=\"number\">Peak</th>"), html);
    assertTrue(html.contains("<b>Peak</b>: highest used memory since the JVM started, shown in the Memory areas and pools table."), html);
    assertFalse(html.contains("title=\"Highest used since the JVM started\""), html);
    assertEquals(""
        + "<div class=\"key-metric\" id=\"metric-heap-used\"><dt>Heap used</dt><dd class=\"key-metric-value\">1.2%</dd>"
        + "<dd class=\"key-metric-meter\"><meter min=\"0\" max=\"1\" high=\"0.85\" optimum=\"0\" value=\"0.01220703125\"></meter></dd><dd class=\"key-metric-detail\">52.4 MB of 4.3 GB</dd></div>"
        + "<div class=\"key-metric\" id=\"metric-heap-committed\"><dt>Heap committed</dt><dd class=\"key-metric-value\">6.2%</dd>"
        + "<dd class=\"key-metric-meter\"><meter min=\"0\" max=\"1\" optimum=\"0\" value=\"0.0625\"></meter></dd><dd class=\"key-metric-detail\">268.4 MB of 4.3 GB</dd></div>"
        + "<div class=\"key-metric\"><dt>Non-heap</dt><dd class=\"key-metric-value\">61.9 MB</dd><dd class=\"key-metric-detail\">66.7 MB committed</dd></div>"
        + "<div class=\"key-metric\" id=\"metric-gc-time\"><dt>GC time</dt><dd class=\"key-metric-value\">0.0%</dd><dd class=\"key-metric-detail\">3 collections, 1,200 ms</dd></div>", metrics(html));
    assertTrue(html.contains("<th>Heap</th><td class=\"number\">52.4 MB</td><td class=\"number\">268.4 MB</td><td class=\"number\">4.3 GB</td>"), html);
    assertTrue(html.contains("<th>Non-heap</th><td class=\"number\">61.9 MB</td><td class=\"number\">66.7 MB</td><td class=\"number\">No limit</td>"), html);
    // The pools follow their area
    assertTrue(html.contains("<td>G1 Eden Space <button"), html);
    assertTrue(html.indexOf("<td>G1 Eden Space") < html.indexOf("<th>Non-heap</th>"), html);
    assertTrue(html.indexOf("<td>Metaspace") > html.indexOf("<th>Non-heap</th>"), html);
    // Known pools explain their usage
    assertTrue(html.contains("<td>G1 Eden Space <button type=\"button\" class=\"info-button link-button\" popovertarget=\"system-info-pool-eden\" aria-label=\"About G1 Eden Space\">"), html);
    assertTrue(html.contains("<td>Metaspace <button type=\"button\" class=\"info-button link-button\" popovertarget=\"system-info-pool-metaspace\" aria-label=\"About Metaspace\">"), html);
    assertTrue(html.contains("<p id=\"system-info-pool-eden\" class=\"info-popover\" popover=\"\">"), html);
    assertTrue(html.contains("a full Eden is normal"), html);
    assertTrue(html.contains("<td class=\"number\">1,200 ms</td><td>G1 Eden Space, G1 Survivor Space</td>"), html);
    assertFalse(html.contains("id=\"cpu-live\""), html);
  }

  @Test
  void explainsTheMemoryPoolsByName() throws Exception {
    String[][] pools = {
        {"Eden Space", "pool-eden"}, {"PS Eden Space", "pool-eden"}, {"Par Eden Space", "pool-eden"},
        {"Survivor Space", "pool-survivor"}, {"PS Survivor Space", "pool-survivor"}, {"G1 Survivor Space", "pool-survivor"},
        {"Tenured Gen", "pool-old"}, {"PS Old Gen", "pool-old"}, {"CMS Old Gen", "pool-old"}, {"G1 Old Gen", "pool-old"},
        {"ZGC Young Generation", "pool-young"}, {"ZGC Old Generation", "pool-old"},
        {"Shenandoah Young Gen", "pool-young"}, {"Shenandoah Old Gen", "pool-old"},
        {"ZHeap", "pool-heap"}, {"Shenandoah", "pool-heap"}, {"Epsilon Heap", "pool-heap"},
        {"Compressed Class Space", "pool-compressed-class-space"},
        {"CodeHeap 'non-nmethods'", "pool-code-cache"}, {"CodeHeap 'profiled nmethods'", "pool-code-cache"},
        {"CodeHeap 'non-profiled nmethods'", "pool-code-cache"}, {"CodeCache", "pool-code-cache"}
    };
    StringBuilder summary = new StringBuilder("<system-summary processors='1'>"
        + "<runtime start='2026-10-23T01:02:03Z' uptime-ms='0'/>"
        + "<memory-area type='heap' used='1' committed='2'/><memory-area type='non-heap' used='3' committed='4'/>");
    for (String[] pool : pools) {
      String type = pool[1].startsWith("pool-code") || pool[1].startsWith("pool-compressed") ? "non-heap" : "heap";
      summary.append("<memory-pool name=\"").append(pool[0]).append("\" type='").append(type).append("' used='1' committed='1'/>");
    }
    summary.append("<memory-pool name='nursery-allocate' type='heap' used='1' committed='1'/>")
        .append("<threads live='1' daemon='0' peak='1' started='1' new='0' runnable='1' blocked='0' waiting='0' timed-waiting='0' terminated='0' deadlocked='0'/>")
        .append("</system-summary>");
    String html = page("bzadmin-system", "system-summary", summary.toString(), "memory");
    for (String[] pool : pools) {
      assertTrue(html.contains("<td>" + pool[0] + " <button type=\"button\" class=\"info-button link-button\" popovertarget=\"system-info-" + pool[1] + "\""), pool[0] + "\n" + html);
    }
    // Other pools, such as those of OpenJ9, have no explanation
    assertTrue(html.contains("<td>nursery-allocate</td>"), html);
  }

  @Test
  void summarisesAJvmWithoutOptionalMetrics() throws Exception {
    String summary = "<system-summary processors='1'>"
        + "<runtime start='2026-10-23T01:02:03Z' uptime-ms='999'/>"
        + "<memory-area type='heap' used='1' committed='2'/><memory-area type='non-heap' used='3' committed='4'/>"
        + "<garbage-collector name='Epsilon' pools='Heap'/>"
        + "<threads live='1' daemon='0' peak='1' started='1' new='0' runnable='1' blocked='0' waiting='0' timed-waiting='0' terminated='0' deadlocked='0'/>"
        + "</system-summary>";
    String unavailable = "<dd class=\"key-metric-value muted\" title=\"Not available\"><span role=\"img\" aria-label=\"Not available\">—</span></dd>";
    String cpu = metrics(page("bzadmin-system", "system-summary", summary));
    assertTrue(cpu.contains("<dt>Process CPU</dt>" + unavailable + "</div>"), cpu);
    assertTrue(cpu.contains("<dt>Load average</dt>" + unavailable + "<dd class=\"key-metric-detail\">1 processor</dd>"), cpu);
    assertTrue(cpu.contains("<dt>CPU time</dt>" + unavailable + "</div>"), cpu);
    assertTrue(cpu.contains("<dt>GC time</dt>" + unavailable + "</div>"), cpu);
    String memory = page("bzadmin-system", "system-summary", summary, "memory");
    assertTrue(metrics(memory).contains("<dt>Heap used</dt><dd class=\"key-metric-value\">1 bytes</dd><dd class=\"key-metric-detail\">No maximum</dd>"), memory);
    assertTrue(metrics(memory).contains("<dt>Heap committed</dt><dd class=\"key-metric-value\">2 bytes</dd><dd class=\"key-metric-detail\">No maximum</dd>"), memory);
    assertTrue(memory.contains("<td>Epsilon</td><td class=\"number\"><span class=\"muted\" title=\"Not available\"><span role=\"img\" aria-label=\"Not available\">—</span></span></td><td class=\"number\"><span class=\"muted\" title=\"Not available\"><span role=\"img\" aria-label=\"Not available\">—</span></span></td>"), memory);
    String none = page("bzadmin-system", "system-summary",
        "<system-summary processors='1'><runtime start='2026-10-23T01:02:03Z' uptime-ms='0'/>"
        + "<memory-area type='heap' used='1' committed='2'/><memory-area type='non-heap' used='3' committed='4'/>"
        + "<threads live='1' daemon='0' peak='1' started='1' new='0' runnable='1' blocked='0' waiting='0' timed-waiting='0' terminated='0'/>"
        + "</system-summary>", "memory");
    assertTrue(none.contains("No garbage collector reported by this JVM."), none);
  }

  @Test
  void showsTheFileSystem() throws Exception {
    String html = storageView("<storage>"
        + "<volume type='ext4' total='32000000000' usable='12000000000' free='13600000000'><location role='application'/><location role='temp'/></volume>"
        + "<volume type='overlay' total='1000000000000' usable='50000000000' free='60000000000'><location role='logs'/></volume>"
        + "<location role='appdata' status='not-configured'/>"
        + "</storage>");
    assertTrue(html.contains("class=\"choice active\" aria-current=\"page\">Storage</a>"), html);
    assertTrue(html.contains("href=\"/ctx/bzadmin/x.html?view=storage\""), html);
    // The fullest first, each named by what it holds
    String metrics = metrics(html);
    assertTrue(metrics.startsWith("<div class=\"key-metric warning\" id=\"metric-volume-1\"><dt>Logs</dt>"), metrics);
    assertTrue(metrics.contains("<dd class=\"key-metric-value\">95.0% full</dd>"), metrics);
    assertTrue(metrics.contains("<dd class=\"key-metric-detail\">50 GB left of 1 TB · overlay</dd>"), metrics);
    assertTrue(metrics.contains("<div class=\"key-metric\" id=\"metric-volume-2\"><dt>Application · Temp</dt>"), metrics);
    assertTrue(metrics.contains("<dd class=\"key-metric-detail\">12 GB left of 32 GB · ext4</dd>"), metrics);
    // The panel: every volume, its type, and the locations not on a volume
    assertTrue(html.contains("<td class=\"roles\">Application, Temp</td><td class=\"type\"><code>ext4</code></td>"), html);
    assertTrue(html.contains("Container layer: the space of the host"), html);
    assertTrue(metrics.contains("<meter min=\"0\" max=\"1\" low=\"0.8\" high=\"0.9\" optimum=\"0\" value=\"0.95\""), metrics);
    assertTrue(html.contains("<th class=\"size\">Full</th><th class=\"size\">Usable</th>"), html);
    assertTrue(html.contains("<td class=\"size\">95.0%</td><td class=\"size\">50 GB <span class=\"tag warning\">Low</span></td>"), html);
    assertTrue(html.contains("<td class=\"size\">62.5%</td><td class=\"size\">12 GB</td>"), html);
    assertTrue(html.contains("<td class=\"roles\">App data</td><td colspan=\"5\">No application data folder</td>"), html);
    assertTrue(html.contains("<h2>Application files</h2>"), html);
    assertTrue(html.contains("Show details</button>"), html);
  }

  @Test
  void showsTheVolumesWithoutTotalOrNone() throws Exception {
    String html = storageView("<storage><volume type='nfs' usable='500000000'><location role='appdata'/></volume>"
        + "<location role='logs' status='unknown'/></storage>");
    String metrics = metrics(html);
    // Under 1 GB with no total to compare with: low
    assertTrue(metrics.contains("<div class=\"key-metric warning\" id=\"metric-volume-1\"><dt>App data</dt>"), metrics);
    assertTrue(metrics.contains("<dd class=\"key-metric-value\">500 MB left</dd>"), metrics);
    assertTrue(metrics.contains("<dd class=\"key-metric-detail\">Total not reported · nfs</dd>"), metrics);
    assertFalse(metrics.contains("<meter"), metrics);
    assertTrue(html.contains("Network volume"), html);
    assertTrue(html.contains("Unknown: the logging framework does not tell where its files are"), html);

    String none = metrics(storageView("<storage><location role='application' status='unavailable'/></storage>"));
    assertTrue(none.contains("<dt>Volume space</dt>"), none);
    assertTrue(none.contains("aria-label=\"Not available\""), none);

    // A small volume is not low for being under 1 GB
    String small = metrics(storageView("<storage><volume type='tmpfs' total='1000000000' usable='600000000'><location role='temp'/></volume></storage>"));
    assertTrue(small.startsWith("<div class=\"key-metric\" id=\"metric-volume-1\">"), small);
  }

  @Test
  void opensTheStorageViewFromItsFormerName() throws Exception {
    String html = systemView("files", "<storage><volume type='ext4' total='2000000000' usable='1500000000'><location role='application'/></volume></storage>");
    assertTrue(html.contains("aria-current=\"page\">Storage</a>"), html);
    assertTrue(html.contains("<h2>Storage "), html);
  }

  private static String storageView(String storage) throws Exception {
    return systemView("storage", storage);
  }

  private static String systemView(String view, String storage) throws Exception {
    String xml = "<root service='bzadmin-system' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/x.html'/><path context='/ctx' info='/bzadmin/x' extension='.html'/>"
        + "<http-parameters><parameter name='view'>" + view + "</parameter></http-parameters>"
        + "<berlioz version='0.14.4' mode='test'/></header>"
        + "<content generator='org.pageseeder.bzadmin.X' name='system-summary' target='main' status='ok'>" + JVM_SUMMARY + "</content>"
        + "<content generator='org.pageseeder.bzadmin.X' name='filesystem' target='main' status='ok'><file-system free-space='50000000000' total-space='1000000000000'/></content>"
        + "<content generator='org.pageseeder.bzadmin.X' name='storage' target='main' status='ok'>" + storage + "</content>"
        + "</root>";
    return OverlayXslt.transform(new StreamSource(new StringReader(xml)));
  }

  @Test
  void listsTheFilesDirectlyInTheFolderSoThatTheTotalAddsUp() throws Exception {
    String xml = "<root service='bzadmin-system-files' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/system/files.html'/><path context='/ctx' info='/bzadmin/system/files' extension='.html'/>"
        + "<http-parameters><parameter name='details'>true</parameter></http-parameters>"
        + "<berlioz version='0.14.6' mode='test'/></header>"
        + "<content generator='org.pageseeder.bzadmin.X' name='filesystem' target='main' status='ok'>"
        + "<file-system free-space='1' total-space='2'>"
        + "<public total-size='11386' total-count='3'><directory name='script' file-size='0' file-count='0'/><directory name='style' file-size='1257' file-count='1'/></public>"
        + "<private total-size='3238' total-count='1'><directory name='xslt' file-size='3238' file-count='1'/></private>"
        + "</file-system></content></root>";
    String html = OverlayXslt.transform(new StreamSource(new StringReader(xml)));
    // Public: 2 files of 10,129 bytes directly in the folder, with the 1 file of 'style'
    assertTrue(html.contains("<tr class=\"top-files\"><td class=\"name\"><code>/</code> <span class=\"muted\">(files directly in the folder)</span></td>"
        + "<td class=\"size\">10.1 KB</td><td class=\"count\">2</td></tr>"), html);
    assertTrue(html.contains("<td><b>Total</b></td><td class=\"size\">11.4 KB</td><td class=\"count\">3</td>"), html);
    // Private: every file is in a directory, so no row for the folder itself
    assertEquals(1, html.split("class=\"top-files\"", -1).length - 1, html);
    assertFalse(html.contains("<sup>*</sup>"), html);
  }

  @Test
  void showsTheSystemPropertiesWithRedactedValues() throws Exception {
    String xml = "<root service='bzadmin-system' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/x.html'/><path context='/ctx' info='/bzadmin/x' extension='.html'/>"
        + "<http-parameters><parameter name='view'>properties</parameter></http-parameters>"
        + "<berlioz version='0.14.5' mode='test'/></header>"
        + "<content generator='org.pageseeder.bzadmin.X' name='system-summary' target='main' status='ok'>" + JVM_SUMMARY + "</content>"
        + "<content generator='org.pageseeder.bzadmin.X' name='sysproperties' target='main' status='ok'><system>"
        + "<property name='file.encoding' value='UTF-8'/><property name='java.vendor' value='Eclipse Adoptium'/>"
        + "<property name='java.version' value='11.0.31'/><property name='java.vm.name' value='OpenJDK 64-Bit Server VM'/>"
        + "<property name='os.arch' value='amd64'/><property name='os.name' value='Linux'/><property name='os.version' value='5.15.0'/>"
        + "<property name='sun.java.command' value='com.example.Main [REDACTED]'/>"
        + "<property name='user.timezone' value='Australia/Sydney'/><property name='zeta.password' value='[REDACTED]'/>"
        + "</system></content>"
        + "</root>";
    String html = OverlayXslt.transform(new StreamSource(new StringReader(xml)));
    assertTrue(html.contains("class=\"choice active\" aria-current=\"page\">Properties</a>"), html);
    assertEquals("<div class=\"key-metric\"><dt>Properties</dt><dd class=\"key-metric-value\">10</dd><dd class=\"key-metric-detail\">2 redacted</dd></div>"
        + "<div class=\"key-metric\"><dt>OS</dt><dd class=\"key-metric-value\">Linux</dd><dd class=\"key-metric-detail\">5.15.0 · amd64</dd></div>"
        + "<div class=\"key-metric\"><dt>Java</dt><dd class=\"key-metric-value\">11.0.31</dd><dd class=\"key-metric-detail\">OpenJDK 64-Bit Server VM · Eclipse Adoptium</dd></div>"
        + "<div class=\"key-metric\"><dt>Encoding</dt><dd class=\"key-metric-value\">UTF-8</dd><dd class=\"key-metric-detail\">Australia/Sydney</dd></div>", metrics(html));
    assertTrue(html.contains("<h2>System properties</h2>"), html);
    // In Berlioz's order (sorted by name), the redacted parts highlighted
    assertTrue(html.contains("<tr><th scope=\"row\">user.timezone</th><td>Australia/Sydney</td></tr>"
        + "<tr><th scope=\"row\">zeta.password</th><td><span class=\"redacted\">[REDACTED]</span></td></tr>"), html);
    assertTrue(html.contains("<tr><th scope=\"row\">sun.java.command</th><td>com.example.Main <span class=\"redacted\">[REDACTED]</span></td></tr>"), html);

    // An encoding other than UTF-8 calls for attention; missing properties are unavailable
    String legacy = metrics(OverlayXslt.transform(new StreamSource(new StringReader(xml
        .replace("value='UTF-8'", "value='Cp1252'").replaceAll("<property name='(os|user)\\.[^>]*>", "")))));
    assertTrue(legacy.contains("<div class=\"key-metric warning\"><dt>Encoding</dt><dd class=\"key-metric-value\">Cp1252</dd></div>"), legacy);
    assertTrue(legacy.contains("<dt>OS</dt><dd class=\"key-metric-value muted\" title=\"Not available\">"), legacy);

    // Not in the other views
    String cpu = OverlayXslt.transform(new StreamSource(new StringReader(xml.replace(">properties</parameter>", ">cpu</parameter>"))));
    assertFalse(cpu.contains("<h2>System properties</h2>"), cpu);
  }

  private static final String THREADS = "<threads live='4' listed='4' cpu-time='true' allocated-bytes='true' deadlocks='0'>"
      + "<thread id='49' name='qtp1409442094-49' priority='5' state='RUNNABLE' alive='true' daemon='false' group='main'"
      + " in-native='true' blocked-count='0' waited-count='12' allocated-bytes='2048000'>"
      + "<origin component='Jetty' role='selector' basis='stack' loader='other'/>"
      + "<activity class='org.eclipse.jetty.io.ManagedSelector' method='nioSelect' file='ManagedSelector.java' line='180'/>"
      + "<times cpu='70000' user='60000' system='10000'/></thread>"
      + "<thread id='51' name='qtp1409442094-51' priority='5' state='TIMED_WAITING' alive='true' daemon='false' group='main'"
      + " blocked-count='3' waited-count='1200' allocated-bytes='1000'>"
      + "<origin component='Jetty' role='idle' basis='stack' loader='other'/>"
      + "<activity class='org.eclipse.jetty.util.BlockingArrayQueue' method='poll' file='BlockingArrayQueue.java' line='219'/>"
      + "<lock name='java.util.concurrent.locks.AbstractQueuedSynchronizer$ConditionObject@1a2b'/>"
      + "<times cpu='14460000' user='12000000' system='2460000'/></thread>"
      + "<thread id='70' name='qtp1409442094-70' priority='5' state='BLOCKED' alive='true' daemon='false' group='main'"
      + " current='true' blocked-count='1' waited-count='0' allocated-bytes='25000000'>"
      + "<origin component='Jetty' role='request' basis='stack' loader='application'/>"
      + "<activity class='org.example.app.Repository' method='load' file='Repository.java' line='42'/>"
      + "<lock name='org.example.app.Repository@3c4d' owner-id='71' owner-name='worker'/>"
      + "<times cpu='12345678901' user='12000000000' system='345678901'/></thread>"
      + "<thread id='2' name='Reference Handler' priority='10' state='RUNNABLE' alive='true' daemon='true' group='system'"
      + " blocked-count='0' waited-count='0'>"
      + "<origin component='JVM' role='internal' basis='name' loader='none'/>"
      + "<activity class='java.lang.ref.Reference' method='waitForReferencePendingList' native='true'/></thread>"
      + "</threads>";

  @Test
  void listsTheThreadsOnTheirOwnPage() throws Exception {
    String html = page("bzadmin-system-threads", "threads", THREADS);
    assertTrue(html.contains("<th class=\"number\">Δ CPU</th>"), html);
    assertTrue(html.contains("<th class=\"number\">Δ Allocated</th>"), html);
    assertTrue(html.contains("<th class=\"number\">Blocked / waited</th>"), html);
    Matcher explanation = Pattern.compile("<p id=\"system-info-thread-columns\"[^>]*>(.*?)</p>").matcher(html);
    assertTrue(explanation.find(), html);
    assertTrue(explanation.group(1).contains("<b>Δ CPU</b>: CPU used since the last refresh, as a share of one processor."), html);
    assertTrue(explanation.group(1).contains("<b>Δ Allocated</b>: memory allocated per second since the last refresh."), html);
    assertTrue(explanation.group(1).contains("<b>Blocked / waited</b>: how many times the thread was blocked on a lock or waited for a notification, since it started."), html);
    assertFalse(html.contains("<abbr title=\"CPU used since"), html);
    assertFalse(html.contains("<abbr title=\"Memory allocated per"), html);
    assertFalse(html.contains("<abbr title=\"Times the thread"), html);
    assertTrue(html.contains("<div id=\"threads-details\">"), html);
    // A panel with the heading, the states and origins, then the filters, hidden until the script filters the rows; the table after it
    assertTrue(html.contains("<section class=\"panel threads-panel\"><h2>Threads</h2><div id=\"threads-overview\">"), html);
    assertTrue(html.contains("<div class=\"panel threads-filter-panel\" hidden>"), html);
    assertTrue(html.indexOf("id=\"threads-overview\"") < html.indexOf("class=\"panel threads-filter-panel\""), html);
    assertTrue(html.indexOf("id=\"threads-delta\"") < html.indexOf("<table class=\"basic-table threads-table is-panel\""), html);
    assertTrue(html.contains("<option value=\"\">All origins</option><option value=\"JVM\">JVM (1)</option><option value=\"Jetty\">Jetty (3)</option>"), html);
    assertTrue(html.contains("id=\"hide-daemon-threads\""), html);
    assertTrue(html.contains("id=\"hide-idle-threads\""), html);
    assertTrue(html.contains("data-component=\"JVM\" data-daemon=\"true\""), html);
    // Refresh is with the key metrics of the System page
    assertFalse(html.contains("id=\"refresh-threads\""), html);
    // By origin, then the listed threads by state to the right
    assertTrue(html.indexOf("<h3>By origin") < html.indexOf("<div class=\"thread-states\"><h3>By state"), html);
    assertTrue(html.contains("</h3><donut-chart values=\"2,1,0,1\" labels=\"Runnable,Blocked,Waiting,Timed waiting\" center=\"4\" center-label=\"threads\"></donut-chart>"), html);
    // By component, the largest first, and by role
    assertTrue(html.contains("<tr><th scope=\"row\">Jetty</th><td class=\"number\">3</td><td><span class=\"tag thread-role idle\">1 idle</span> "
        + "<span class=\"tag thread-role request\">1 request</span> <span class=\"tag thread-role selector\">1 selector</span></td></tr>"
        + "<tr><th scope=\"row\">JVM</th><td class=\"number\">1</td><td><span class=\"tag thread-role internal\">1 internal</span></td></tr>"), html);
  }

  @Test
  void listsEachThreadInARow() throws Exception {
    String html = page("bzadmin-system-threads", "threads", THREADS);
    assertTrue(html.contains("<span class=\"thread-name\">qtp1409442094-49</span>"), html);
    assertFalse(html.contains("title=\"49: qtp1409442094-49"), html);
    assertFalse(html.contains("class=\"thread-component\" title="), html);
    // Each row: its role as a class, origin, state with the lock it waits for, activity, counters
    assertTrue(html.contains("<tr class=\"selector\" data-id=\"49\" data-component=\"Jetty\">"), html);
    assertTrue(html.contains("<tr class=\"idle\" data-id=\"51\" data-component=\"Jetty\">"), html);
    assertTrue(html.contains("<span class=\"thread-component\">Jetty</span> <span class=\"tag thread-role selector\">selector</span>"), html);
    assertTrue(html.contains("<svg-icon name=\"stop\"></svg-icon> blocked</span>"), html);
    assertTrue(html.contains("on Repository@3c4d, held by worker (71)"), html);
    assertFalse(html.contains("class=\"thread-lock\" title="), html);
    assertFalse(html.contains("<code class=\"\" title="), html);
    assertFalse(html.contains("<code class=\"jdk\" title="), html);
    assertFalse(html.contains("on AbstractQueuedSynchronizer$ConditionObject@1a2b"), "Not for idle threads waiting without owner");
    assertTrue(html.contains("<code class=\"\">Repository.load</code>"), html);
    assertTrue(html.contains("<code class=\"jdk\">Reference.waitForReferencePendingList</code>"), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"12345678901\">12.3 s</td>"), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"14460000\">14 ms</td>"), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"70000\">0.1 ms</td>"), html);
    assertTrue(html.contains("<td class=\"number cpu-delta\" data-cpu=\"70000\">–</td>"), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"25000000\">25 MB</td>"), html);
    assertTrue(html.contains("data-allocated=\"25000000\">–</td>"), html);
    assertTrue(html.contains("<td class=\"number\" data-sort=\"3\">3 / 1,200</td>"), html);
    assertTrue(html.contains("<span class=\"tag\">this request</span>"), html);
    assertTrue(html.contains("data-href=\"/ctx/bzadmin/system/thread.html?id=70\" aria-label=\"Stack of qtp1409442094-70\">"), html);
    assertTrue(html.contains("<dialog id=\"thread-dialog\""), html);
    assertFalse(html.contains("callout"), html);
  }

  @Test
  void warnsOfDeadlocksAndLeavesOutUnavailableCounters() throws Exception {
    String html = page("bzadmin-system-threads", "threads",
        "<threads live='3000' listed='2000' truncated='true' cpu-time='false' allocated-bytes='false' deadlocks='2'>"
        + "<thread id='5' name='worker' priority='5' state='BLOCKED' alive='true' daemon='false' deadlocked='true' blocked-count='1' waited-count='0'>"
        + "<origin component='Unknown' role='running' basis='none' loader='system'/>"
        + "<lock name='java.lang.Object@1' owner-id='6' owner-name='other'/></thread></threads>");
    assertTrue(html.contains("<p class=\"callout alert\"><svg-icon name=\"warning\"></svg-icon> 2 threads are deadlocked"), html);
    assertTrue(html.contains("Only the first 1 of 3,000 threads are listed."), html);
    assertTrue(html.contains("<span class=\"tag warning\">deadlocked</span>"), html);
    assertTrue(html.contains("<span class=\"thread-component\">Unknown</span>"), html);
    assertFalse(html.contains(">Allocated</th>"), html);
    assertFalse(html.contains(">Δ Allocated</th>"), html);
    assertFalse(html.contains("allocated-delta"), html);
    assertFalse(html.contains("cpu-delta"), html);
  }

  @Test
  void showsAThreadWithItsStack() throws Exception {
    String html = page("bzadmin-system-thread", "thread",
        "<thread id='70' name='qtp1409442094-70' priority='5' state='BLOCKED' alive='true' daemon='false' group='main'"
        + " blocked-count='1' waited-count='0' allocated-bytes='25000000' frames='300' stack-truncated='true'>"
        + "<origin component='Jetty' role='request' basis='stack' loader='application'/>"
        + "<activity class='org.example.app.Repository' method='load' file='Repository.java' line='42'/>"
        + "<lock name='org.example.app.Repository@3c4d' owner-id='71' owner-name='worker'/>"
        + "<times cpu='12345678901' user='12000000000' system='345678901'/>"
        + "<stacktrace><element class='org.example.app.Repository' method='load' filename='Repository.java' line='42'/>"
        + "<element class='org.example.app.Service' method='get' filename='Service.java' line='7'><locked class='org.example.app.Service' identity='5e6f'/></element>"
        + "<element class='java.lang.Thread' method='run' filename='Thread.java' line='829'/></stacktrace>"
        + "<locked-synchronizers><locked class='java.util.concurrent.locks.ReentrantLock$NonfairSync' identity='7a8b'/></locked-synchronizers>"
        + "</thread>");
    assertTrue(html.contains("<div id=\"thread-info\">"), html);
    assertTrue(html.contains("<td>Jetty, request<small> (from the code the thread runs; context class loader: application)</small></td>"), html);
    assertTrue(html.contains("on <code>org.example.app.Repository@3c4d</code>, held by worker (71)"), html);
    assertTrue(html.contains("<td>12.3 s<small> (user 12.0 s, system 346 ms)</small></td>"), html);
    assertTrue(html.contains("<li class=\"\"><code>org.example.app.Repository.load(Repository.java:42)</code></li>"), html);
    assertTrue(html.contains("<br><small>holds <code>org.example.app.Service@5e6f</code></small>"), html);
    assertTrue(html.contains("<li class=\"jdk\"><code>java.lang.Thread.run(Thread.java:829)</code></li>"), html);
    assertTrue(html.contains("Only the top 3 of 300 frames are shown."), html);
    assertTrue(html.contains("<li><code>java.util.concurrent.locks.ReentrantLock$NonfairSync@7a8b</code></li>"), html);
    String ended = page("bzadmin-system-thread", "thread", "<no-thread id='70' reason='not-found'/>");
    assertTrue(ended.contains("Thread 70 has ended, or never existed."), ended);
  }

  static String page(String service, String name, String content) throws Exception {
    return page(service, name, content, "");
  }

  /** A page with the given 'view' parameter. */
  static String page(String service, String name, String content, String view) throws Exception {
    String xml = "<root service='" + service + "' group='bzadmin'>"
        + "<header><location path='/ctx/bzadmin/x.html'/><path context='/ctx' info='/bzadmin/x' extension='.html'/>"
        + "<http-parameters><parameter name='view'>" + view + "</parameter></http-parameters>"
        + "<berlioz version='0.14.4' mode='test'/></header>"
        + "<content generator='org.pageseeder.bzadmin.X' name='" + name + "' target='main' status='ok'>"
        + content + "</content></root>";
    return OverlayXslt.transform(new StreamSource(new StringReader(xml)));
  }

}
