package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

  private static RequestLine line(String address, int status, String agent) {
    RequestLine line = RequestLine.parse(address + " - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" " + status + " 1 \"-\" \"" + agent + "\"");
    assertNotNull(line);
    return line;
  }

}
