package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The lines of a request log in the extended NCSA and NCSA formats.
 */
final class RequestLineTest {

  @Test
  void parsesJettysExtendedFormat() {
    RequestLine r = parse("203.0.113.7 - - [10/Dec/2026:07:56:24 +0000] \"GET /home.html?q=1 HTTP/1.1\" 200 5123 \"https://example.org/\" \"Mozilla/5.0 (X11; Linux)\"");
    assertEquals("203.0.113.7", r.address);
    assertEquals("-", r.user);
    assertEquals(OffsetDateTime.parse("2026-12-10T07:56:24Z"), r.time);
    assertEquals("GET", r.method);
    assertEquals("/home.html?q=1", r.target);
    assertEquals("HTTP/1.1", r.protocol);
    assertEquals(200, r.status);
    assertEquals(5123, r.bytes);
    assertEquals("https://example.org/", r.referer);
    assertEquals("Mozilla/5.0 (X11; Linux)", r.agent);
    assertTrue(r.extended());
  }

  @Test
  void parsesTheNcsaFormat() {
    RequestLine r = parse("2001:db8::1 - alice [10/Dec/2026:07:56:24 -0530] \"POST /api HTTP/2.0\" 404 -");
    assertEquals("2001:db8::1", r.address);
    assertEquals("alice", r.user);
    assertEquals(OffsetDateTime.parse("2026-12-10T07:56:24-05:30"), r.time);
    assertEquals(-1, r.bytes, "No bytes");
    assertNull(r.referer);
    assertNull(r.agent);
    assertFalse(r.extended());
  }

  @Test
  void ignoresTheFieldsAfterAFormat() {
    // Jetty 9's latency after the extended fields
    RequestLine latency = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 10 \"-\" \"curl/8\" 15");
    assertEquals("curl/8", latency.agent);
    // Not two quoted fields: NCSA, the rest ignored
    RequestLine other = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 10 15 ms");
    assertFalse(other.extended());
    assertEquals(10, other.bytes);
    RequestLine one = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 10 \"-\"");
    assertFalse(one.extended(), "A referrer without a User Agent");
  }

  @Test
  void unescapesQuotedFields() {
    RequestLine r = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET /a\\\"b HTTP/1.1\" 200 1 \"-\" \"Agent \\\"x\\\" \\\\ y\"");
    assertEquals("/a\"b", r.target);
    assertEquals("Agent \"x\" \\ y", r.agent);
    // A quote that is not before a space or the end does not end the field
    RequestLine q = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET /a\"b HTTP/1.1\" 200 1");
    assertEquals("/a\"b", q.target);
  }

  @Test
  void keepsARequestLineThatIsNotThreeParts() {
    RequestLine bad = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"\\x16\\x03\\x01\" 400 0 \"-\" \"-\"");
    assertNull(bad.method);
    assertNull(bad.protocol);
    assertEquals("\\x16\\x03\\x01", bad.target);
    RequestLine two = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET /\" 400 0");
    assertNull(two.method);
    assertEquals("GET /", two.target);
    RequestLine empty = parse("192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"\" 400 0");
    assertEquals("", empty.target);
  }

  @Test
  void keepsARequestWhoseTimeDoesNotParse() {
    RequestLine r = parse("192.0.2.1 - - [2026-12-10 07:56:24] \"GET / HTTP/1.1\" 200 1");
    assertNull(r.time);
    assertEquals(200, r.status);
    assertNull(RequestLine.parseTime("31/Feb/2026:07:56:24 +0000"));
    assertNull(RequestLine.parseTime("10/Dex/2026:07:56:24 +0000"));
    assertNull(RequestLine.parseTime("10/Dec/2026:07:56:24 0000"));
  }

  @ParameterizedTest
  @ValueSource(strings = {
      "",
      "2026-12-10 07:56:24.003 [main] INFO o.e.j.s.Server - Started",
      "192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 20 1",
      "192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 2000 1",
      "192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 x",
      "192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200",
      "192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1 200 1",
      "192.0.2.1 - - 10/Dec/2026:07:56:24 +0000 \"GET / HTTP/1.1\" 200 1",
      "server 192.0.2.1 - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 1",
      "192.0.2.1  - - [10/Dec/2026:07:56:24 +0000] \"GET / HTTP/1.1\" 200 1"})
  void recognizesNeitherFormat(String line) {
    assertNull(RequestLine.parse(line), line);
  }

  private static RequestLine parse(String line) {
    RequestLine r = RequestLine.parse(line);
    assertNotNull(r, line);
    return r;
  }

}
