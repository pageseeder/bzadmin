package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The addresses and filters of the requests of a request log.
 */
final class RequestFilterTest {

  @ParameterizedTest
  @CsvSource({
      "192.0.2.7, 192.0.2.0/24",
      "[192.0.2.7], 192.0.2.0/24",
      "::ffff:192.0.2.7, 192.0.2.0/24",
      "0:0:0:0:0:ffff:c000:207, 192.0.2.0/24",
      "2001:db8:1:2::7, 2001:db8:1::/48",
      "2001:db8::1, 2001:db8::/48",
      "[2001:DB8:0:0:0:0:0:1], 2001:db8::/48",
      "::1, ::/48",
      "fe80::1:2:192.0.2.1, fe80::/48"})
  void countsAnAddressInItsRange(String address, String range) {
    IpAddress ip = IpAddress.parse(address);
    assertNotNull(ip, address);
    assertEquals(range, ip.range());
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "localhost", "example.org", "192.0.2", "192.0.2.256", "1.2.3.4.5", "192.0.2.1a", "::1::", "1:2:3:4:5:6:7:8:9",
      "1:2:3:4:5:6:7", "12345::", "g::1", "::١", "1::2:3:4:5:6:7:8", "-"})
  void readsNoNameAsAnAddress(String text) {
    assertNull(IpAddress.parse(text), text);
  }

  @ParameterizedTest
  @CsvSource({
      "127.0.0.1, true", "127.255.0.9, true", "10.1.2.3, true", "172.16.0.1, true", "172.31.255.255, true",
      "172.32.0.1, false", "172.15.0.1, false", "192.168.1.1, true", "192.169.1.1, false", "169.254.0.1, true",
      "100.64.0.1, true", "100.128.0.1, false", "203.0.113.7, false", "::ffff:127.0.0.1, true", "::1, true",
      "::2, false", "::, false", "fc00::1, true", "fd12:3456::1, true", "fe80::1, true", "febf::1, true",
      "fec0::1, false", "2001:db8::1, false"})
  void tellsInternalAddresses(String address, boolean internal) {
    IpAddress ip = IpAddress.parse(address);
    assertNotNull(ip, address);
    assertEquals(internal, ip.isInternal(), address);
  }

  @ParameterizedTest
  @CsvSource({
      "127.0.0.1, LOOPBACK", "::1, LOOPBACK", "::ffff:127.0.0.1, LOOPBACK", "10.1.2.3, PRIVATE", "172.16.0.1, PRIVATE",
      "192.168.1.1, PRIVATE", "fd12:3456::1, PRIVATE", "169.254.0.1, LINK_LOCAL", "fe80::1, LINK_LOCAL",
      "100.64.0.1, SHARED", "100.127.255.255, SHARED", "100.128.0.1, PUBLIC", "203.0.113.7, PUBLIC", "::, PUBLIC",
      "2001:db8::1, PUBLIC"})
  void tellsTheScopeOfAnAddress(String address, IpAddress.Scope scope) {
    IpAddress ip = IpAddress.parse(address);
    assertNotNull(ip, address);
    assertEquals(scope, ip.scope(), address);
  }

  @ParameterizedTest
  @CsvSource({
      "10.1.2.0/24, PRIVATE", "172.31.255.0/24, PRIVATE", "127.0.0.0/24, LOOPBACK", "::/48, LOOPBACK",
      "fe80::/48, LINK_LOCAL", "fd12:3456::/48, PRIVATE", "100.64.0.0/24, SHARED", "203.0.113.0/24, PUBLIC",
      "2001:db8::/48, PUBLIC"})
  void tellsTheScopeOfARange(String cidr, IpAddress.Scope scope) {
    assertEquals(scope, IpAddress.rangeScope(cidr), cidr);
  }

  @Test
  void tellsNoScopeOfANameAsARange() {
    assertNull(IpAddress.rangeScope("example.org"));
  }

  @Test
  void filtersByStatusCodeAndClass() {
    RequestFilter filter = RequestFilter.of(" 4XX, 500 ", null, null);
    assertEquals("4xx,500", filter.status());
    assertTrue(filter.matches(line("192.0.2.1", 404, "-")));
    assertTrue(filter.matches(line("192.0.2.1", 500, "-")));
    assertFalse(filter.matches(line("192.0.2.1", 200, "-")));
    assertFalse(filter.matches(line("192.0.2.1", 503, "-")));
  }

  @Test
  void filtersByAddressOrRange() {
    RequestFilter address = RequestFilter.of(null, "192.0.2.7", null);
    assertTrue(address.matches(line("192.0.2.7", 200, "-")));
    assertTrue(address.matches(line("::ffff:192.0.2.7", 200, "-")), "The same client, mapped");
    assertFalse(address.matches(line("192.0.2.8", 200, "-")));
    RequestFilter v4 = RequestFilter.of(null, "192.0.2.0/24", null);
    assertTrue(v4.matches(line("192.0.2.200", 200, "-")));
    assertFalse(v4.matches(line("192.0.3.1", 200, "-")));
    assertFalse(v4.matches(line("2001:db8::1", 200, "-")));
    assertFalse(v4.matches(line("proxy.example.org", 200, "-")), "Not an address");
    RequestFilter v6 = RequestFilter.of(null, "2001:db8::/32", null);
    assertTrue(v6.matches(line("2001:db8:ffff::1", 200, "-")));
    assertFalse(v6.matches(line("2001:db9::1", 200, "-")));
    RequestFilter mapped = RequestFilter.of(null, "::ffff:192.0.2.0/120", null);
    assertTrue(mapped.matches(line("192.0.2.9", 200, "-")), "A mapped range is an IPv4 range");
    assertTrue(RequestFilter.of(null, "0.0.0.0/0", null).matches(line("198.51.100.1", 200, "-")));
    assertTrue(RequestFilter.of(null, "192.0.2.0/23", null).matches(line("192.0.3.1", 200, "-")));
  }

  @Test
  void filtersByUserAgentIgnoringCase() {
    RequestFilter filter = RequestFilter.of(null, null, "BOT");
    assertTrue(filter.matches(line("192.0.2.1", 200, "Googlebot/2.1")));
    assertFalse(filter.matches(line("192.0.2.1", 200, "Mozilla/5.0")));
    RequestLine ncsa = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 1");
    assertNotNull(ncsa);
    assertFalse(filter.matches(ncsa), "No User Agent");
  }

  @Test
  void combinesTheFilters() {
    RequestFilter filter = RequestFilter.of("404", "192.0.2.0/24", "bot");
    assertTrue(filter.matches(line("192.0.2.1", 404, "bot")));
    assertFalse(filter.matches(line("192.0.2.1", 200, "bot")));
    assertFalse(filter.matches(line("198.51.100.1", 404, "bot")));
    assertFalse(filter.matches(line("192.0.2.1", 404, "browser")));
    assertEquals(3, filter.parameters().size());
  }

  @Test
  void filtersByGroupOfUserAgent() {
    RequestFilter filter = RequestFilter.of(null, null, null, "googlebot");
    assertTrue(filter.matches(line("192.0.2.1", 200, "Mozilla/5.0 (compatible; Googlebot/2.1; +http://www.google.com/bot.html)")));
    assertFalse(filter.matches(line("192.0.2.1", 200, "curl/8.4.0")));
    assertEquals("agent-group", filter.parameters().get(0)[0]);
    assertFalse(filter.isEmpty());
    RequestFilter both = RequestFilter.of(null, null, "2.1", "Googlebot");
    assertFalse(both.matches(line("192.0.2.1", 200, "Mozilla/5.0 (compatible; Googlebot/2.0; +http://www.google.com/bot.html)")));
    assertEquals("agent-group", assertThrows(RequestFilter.Invalid.class, () -> RequestFilter.of(null, null, null, "x".repeat(257))).parameter());
  }

  @Test
  void filtersByPathWithoutTheQuery() {
    RequestFilter filter = RequestFilter.of(null, null, null, null, " /wp-login.php ");
    assertEquals("/wp-login.php", filter.path());
    assertEquals(List.of("path"), filter.parameters().stream().map(p -> p[0]).collect(Collectors.toList()));
    assertTrue(filter.matches(request("/wp-login.php")));
    assertTrue(filter.matches(request("/wp-login.php?redirect_to=%2F")), "The query is not part of the path");
    assertFalse(filter.matches(request("/WP-LOGIN.PHP")), "Paths are case-sensitive");
    assertFalse(filter.matches(request("/blog/wp-login.php")), "An exact path, not a part of one");
    assertFalse(filter.matches(request("/wp-login.php/")));
    assertFalse(filter.matches(request("/wp-login%2Ephp")), "Paths are compared as logged, not decoded");
  }

  @Test
  void filtersByTheStartOfThePath() {
    RequestFilter filter = RequestFilter.of(null, null, null, null, "/wp-admin/*");
    assertEquals("/wp-admin/*", filter.path());
    assertTrue(filter.matches(request("/wp-admin/")));
    assertTrue(filter.matches(request("/wp-admin/install.php?step=1")));
    assertFalse(filter.matches(request("/wp-admin")));
    assertFalse(filter.matches(request("/index.html?next=/wp-admin/")), "The query is not part of the path");
    assertTrue(RequestFilter.of(null, null, null, null, "*").matches(request("/anything")), "Every path");
    assertFalse(RequestFilter.of(null, null, null, null, "/a*b").matches(request("/axb")), "A '*' inside is not a wildcard");
    assertTrue(RequestFilter.of(null, null, null, null, "/a*b").matches(request("/a*b")));
  }

  @Test
  void filtersByTheEndOfThePath() {
    RequestFilter filter = RequestFilter.of(null, null, null, null, " *.php ");
    assertEquals("*.php", filter.path());
    assertTrue(filter.matches(request("/wp-login.php")));
    assertTrue(filter.matches(request("/blog/index.php?page=a.html")), "The query is not part of the path");
    assertFalse(filter.matches(request("/index.html?next=/a.php")), "The query is not part of the path");
    assertFalse(filter.matches(request("/wp-login.PHP")), "Paths are case-sensitive");
    assertFalse(filter.matches(request("/index.php/a")));
    assertFalse(filter.matches(request("/index.php5")));
    assertFalse(filter.matches(request("/aphp")), "The dot is a dot");
    assertFalse(RequestFilter.of(null, null, null, null, "*a*b").matches(request("/axb")), "A '*' inside is not a wildcard");
  }

  @Test
  void filtersByAPartOfThePath() {
    RequestFilter filter = RequestFilter.of(null, null, null, null, "*.php*");
    assertEquals("*.php*", filter.path());
    assertTrue(filter.matches(request("/index.php")));
    assertTrue(filter.matches(request("/index.php/a")));
    assertTrue(filter.matches(request("/index.php5")));
    assertFalse(filter.matches(request("/index.html?next=/a.php")), "The query is not part of the path");
    assertTrue(RequestFilter.of(null, null, null, null, "**").matches(request("/anything")), "Every path");
  }

  @Test
  void filtersTargetsThatAreNotPathsAsText() {
    assertTrue(RequestFilter.of(null, null, null, null, "*").matches(request("*")));
    assertTrue(RequestFilter.of(null, null, null, null, "http://example.org/*").matches(request("http://example.org/a?b")));
    RequestLine invalid = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"\\x16\\x03\" 400 1");
    assertNotNull(invalid);
    assertNull(invalid.method);
    assertTrue(RequestFilter.of(null, null, null, null, "\\x16*").matches(invalid), "The whole request line is the target");
  }

  @Test
  void refusesALongPathFilter() {
    assertEquals("path", assertThrows(RequestFilter.Invalid.class,
        () -> RequestFilter.of(null, null, null, null, "/" + "x".repeat(RequestFilter.MAX_PATH))).parameter());
    assertNotNull(RequestFilter.of(null, null, null, null, "/" + "x".repeat(RequestFilter.MAX_PATH - 1)));
    assertSame(RequestFilter.NONE, RequestFilter.of(null, null, null, null, " "));
  }

  @Test
  void filtersByMethodIgnoringCase() {
    RequestFilter filter = RequestFilter.of(null, null, null, null, null, " post, Head ");
    assertEquals("POST,HEAD", filter.method());
    assertEquals(List.of("method"), filter.parameters().stream().map(p -> p[0]).collect(Collectors.toList()));
    assertTrue(filter.matches(method("POST")));
    assertTrue(filter.matches(method("HEAD")));
    assertTrue(filter.matches(method("post")), "Methods are compared ignoring case");
    assertFalse(filter.matches(method("GET")));
    assertFalse(filter.matches(invalidRequest()), "No method");
  }

  @Test
  void filtersTheRequestLinesWithoutAMethod() {
    RequestFilter none = RequestFilter.of(null, null, null, null, null, "-");
    assertTrue(none.matches(invalidRequest()));
    assertFalse(none.matches(method("GET")));
    RequestFilter both = RequestFilter.of(null, null, null, null, null, "GET,-");
    assertTrue(both.matches(invalidRequest()));
    assertTrue(both.matches(method("GET")));
    RequestFilter combined = RequestFilter.of(null, null, null, null, "/wp-login.php", "POST");
    assertTrue(combined.matches(RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"POST /wp-login.php HTTP/1.1\" 200 1")));
    assertFalse(combined.matches(RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET /wp-login.php HTTP/1.1\" 200 1")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"GET,", ",GET", "GET;POST", "G3T", "M-SEARCH", "--", "GET,,POST", "A,B,C,D,E,F,G,H,I,J,K,L,M,N,O,P,Q"})
  void refusesAnInvalidMethodFilter(String value) {
    assertEquals("method", assertThrows(RequestFilter.Invalid.class, () -> RequestFilter.of(null, null, null, null, null, value)).parameter(), value);
  }

  @Test
  void refusesALongMethodFilter() {
    assertEquals("method", assertThrows(RequestFilter.Invalid.class,
        () -> RequestFilter.of(null, null, null, null, null, "X".repeat(RequestFilter.MAX_METHOD + 1))).parameter());
    assertNotNull(RequestFilter.of(null, null, null, null, null, "A,B,C,D,E,F,G,H,I,J,K,L,M,N,O,P"));
  }

  @Test
  void filtersByHourInTheZoneOnAnyDay() {
    ZoneId sydney = ZoneId.of("Australia/Sydney");
    RequestFilter filter = RequestFilter.builder().hour("09").zone(sydney).build();
    assertEquals(9, filter.hour());
    assertEquals(List.of("hour"), filter.parameters().stream().map(p -> p[0]).collect(Collectors.toList()));
    assertEquals("9", filter.parameters().get(0)[1], "Without its leading zero");
    // 22:30 UTC is 09:30 the next day in Sydney (UTC+11 in December)
    assertTrue(filter.matches(at("09/Dec/2026:22:30:00 +0000")));
    assertTrue(filter.matches(at("10/Dec/2026:09:00:00 +1100")), "The same hour as logged in the zone");
    assertTrue(filter.matches(at("01/Dec/2026:22:59:59 +0000")), "On another day");
    assertFalse(filter.matches(at("09/Dec/2026:23:00:00 +0000")));
    assertFalse(filter.matches(at("09/Dec/2026:09:30:00 +0000")), "09:30 UTC is not 09:30 in Sydney");
    assertTrue(RequestFilter.builder().hour("0").zone(sydney).build().matches(at("09/Dec/2026:13:00:00 +0000")), "Midnight");
    assertTrue(RequestFilter.builder().hour("23").zone(sydney).build().matches(at("09/Dec/2026:12:59:00 +0000")));
  }

  @Test
  void matchesBothHoursRepeatedWhenClocksGoBack() {
    // Sydney goes back from 03:00 to 02:00 on 5 April 2026: 02:30 happens at 15:30 and 16:30 UTC
    RequestFilter filter = RequestFilter.builder().hour("2").zone(ZoneId.of("Australia/Sydney")).build();
    assertTrue(filter.matches(at("04/Apr/2026:15:30:00 +0000")));
    assertTrue(filter.matches(at("04/Apr/2026:16:30:00 +0000")));
  }

  @Test
  void doesNotMatchAnHourWithoutATime() {
    RequestLine untimed = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:25:56:24 +0000] \"GET / HTTP/1.1\" 200 1");
    assertNotNull(untimed);
    assertNull(untimed.time);
    assertFalse(RequestFilter.builder().hour("7").zone(ZoneOffset.UTC).build().matches(untimed));
  }

  @ParameterizedTest
  @ValueSource(strings = {"24", "-1", "1-2", "9-17", "007", "x", "1.5", "+1"})
  void refusesAnInvalidHourFilter(String value) {
    assertEquals("hour", assertThrows(RequestFilter.Invalid.class,
        () -> RequestFilter.builder().hour(value).zone(ZoneOffset.UTC).build()).parameter(), value);
  }

  @Test
  void filtersByReferer() {
    RequestFilter filter = referer(" https://example.org/a?b=1 ", null);
    assertEquals("https://example.org/a?b=1", filter.referer());
    assertEquals(List.of("referer"), filter.parameters().stream().map(p -> p[0]).collect(Collectors.toList()));
    assertTrue(filter.matches(referred("https://example.org/a?b=1")));
    assertFalse(filter.matches(referred("https://example.org/a")), "An exact referrer, with its query");
    assertFalse(filter.matches(referred("https://EXAMPLE.org/a?b=1")), "Referrers are compared as logged");
    RequestFilter start = referer("https://example.org/*", null);
    assertTrue(start.matches(referred("https://example.org/")));
    assertTrue(start.matches(referred("https://example.org/a/b?c")));
    assertFalse(start.matches(referred("http://example.org/a")));
    RequestFilter end = referer("*.php", null);
    assertTrue(end.matches(referred("https://example.org/a.php")));
    assertFalse(end.matches(referred("https://example.org/a.php?b=1")), "The query is part of the referrer");
    assertTrue(referer("*.php*", null).matches(referred("https://example.org/a.php?b=1")));
    RequestFilter none = referer("-", null);
    assertTrue(none.matches(referred("-")));
    assertFalse(none.matches(referred("https://example.org/")));
  }

  @Test
  void filtersByTheHostOfTheReferer() {
    RequestFilter filter = referer(null, " WWW.Google.com ");
    assertEquals("www.google.com", filter.refererHost(), "In lower case");
    assertEquals(List.of("referer-host"), filter.parameters().stream().map(p -> p[0]).collect(Collectors.toList()));
    assertTrue(filter.matches(referred("https://www.google.com/")));
    assertTrue(filter.matches(referred("http://www.google.com:80/search?q=x")), "Any scheme and port");
    assertFalse(filter.matches(referred("https://google.com/")));
    assertFalse(filter.matches(referred("https://example.org/?r=https://www.google.com/")));
    assertFalse(filter.matches(referred("-")));
    assertTrue(referer(null, "-").matches(referred("-")), "The requests without a referrer");
    assertFalse(referer(null, "-").matches(referred("www.google.com")), "Not a URL: no host, not none either");
  }

  @Test
  void doesNotMatchARefererFilterWithoutAReferer() {
    RequestLine ncsa = request("/index.html");
    assertNull(ncsa.referer);
    assertFalse(referer("-", null).matches(ncsa));
    assertFalse(referer("*", null).matches(ncsa));
    assertFalse(referer(null, "-").matches(ncsa));
  }

  @ParameterizedTest
  @CsvSource(value = {
      "https://www.google.com/, www.google.com",
      "http://User:pw@Example.ORG:8080/a?b#c, example.org",
      "https://example.org?q=1, example.org",
      "https://example.org#top, example.org",
      "https://[2001:db8::1]:8443/x, [2001:db8::1]",
      "android-app://com.google.android.gm/, com.google.android.gm",
      "-, -",
      "www.google.com, ",
      "https:///path, ",
      "://example.org/, ",
      "1http://example.org/, ",
      "https://[2001:db8::1/x, ",
      "'', "})
  void readsTheHostOfAReferer(String referer, String host) {
    assertEquals(host, RequestFilter.refererHost(referer));
  }

  @Test
  void refusesALongRefererFilter() {
    assertEquals("referer", assertThrows(RequestFilter.Invalid.class,
        () -> referer("https://example.org/" + "x".repeat(RequestFilter.MAX_REFERER), null)).parameter());
    assertEquals("referer-host", assertThrows(RequestFilter.Invalid.class,
        () -> referer(null, "x".repeat(RequestFilter.MAX_REFERER_HOST + 1))).parameter());
    assertNotNull(referer(null, "x".repeat(RequestFilter.MAX_REFERER_HOST)));
    assertSame(RequestFilter.NONE, referer(" ", " "));
  }

  @Test
  void ignoresBlankParameters() {
    assertSame(RequestFilter.NONE, RequestFilter.of("", " ", null));
    assertTrue(RequestFilter.NONE.isEmpty());
  }

  @ParameterizedTest
  @CsvSource(value = {
      "status, 40", "status, 4xy", "status, 0xx", "status, 404;500", "status, 404,", "status, 1000",
      "status, 1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17",
      "ip, localhost", "ip, 192.0.2.0/33", "ip, 192.0.2.0/", "ip, 192.0.2.0/-1", "ip, 2001:db8::/129", "ip, ::ffff:192.0.2.0/64",
      "ip, 192.0.2.0/24/1"}, ignoreLeadingAndTrailingWhitespace = false, delimiterString = ", ")
  void refusesAnInvalidFilter(String parameter, String value) {
    RequestFilter.Invalid ex = assertThrows(RequestFilter.Invalid.class,
        () -> RequestFilter.of("status".equals(parameter) ? value : null, "ip".equals(parameter) ? value : null, null));
    assertEquals(parameter, ex.parameter());
  }

  @Test
  void refusesALongUserAgentFilter() {
    assertEquals("agent", assertThrows(RequestFilter.Invalid.class, () -> RequestFilter.of(null, null, "x".repeat(257))).parameter());
    assertNotNull(RequestFilter.of(null, null, "x".repeat(256)));
  }

  private static RequestLine at(String time) {
    RequestLine line = RequestLine.parse("192.0.2.1 - - [" + time + "] \"GET / HTTP/1.1\" 200 1");
    assertNotNull(line);
    assertNotNull(line.time);
    return line;
  }

  private static RequestLine method(String method) {
    RequestLine line = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"" + method + " / HTTP/1.1\" 200 1");
    assertNotNull(line);
    assertEquals(method, line.method);
    return line;
  }

  private static RequestLine invalidRequest() {
    RequestLine line = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"\\x16\\x03\" 400 1");
    assertNotNull(line);
    assertNull(line.method);
    return line;
  }

  private static RequestFilter referer(String referer, String host) {
    return RequestFilter.builder().referer(referer).refererHost(host).build();
  }

  private static RequestLine referred(String referer) {
    RequestLine line = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 1 \"" + referer + "\" \"curl/8.0\"");
    assertNotNull(line);
    assertEquals(referer, line.referer);
    return line;
  }

  private static RequestLine request(String target) {
    RequestLine line = RequestLine.parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET " + target + " HTTP/1.1\" 200 1");
    assertNotNull(line);
    assertEquals(target, line.target);
    return line;
  }

  private static RequestLine line(String address, int status, String agent) {
    RequestLine line = RequestLine.parse(address + " - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" " + status + " 1 \"-\" \"" + agent + "\"");
    assertNotNull(line);
    return line;
  }

}
