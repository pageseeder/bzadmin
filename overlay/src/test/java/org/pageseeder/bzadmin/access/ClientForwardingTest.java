package org.pageseeder.bzadmin.access;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Whether the container applied the forwarded client address of a request.
 */
final class ClientForwardingTest {

  @Test
  void isUnknownWithoutHeader() {
    ClientForwarding local = ClientForwarding.of("127.0.0.1", List.of(), List.of(), false);
    assertNull(local.header());
    assertNull(local.applied());
    assertTrue(local.internal());
    ClientForwarding remote = ClientForwarding.of("203.0.113.7", List.of(), List.of(), false);
    assertFalse(remote.internal());
    assertNull(remote.applied());
    assertFalse(ClientForwarding.of(null, List.of(), List.of(), false).internal());
  }

  @Test
  void isAppliedWhenTomcatMarksTheRequest() {
    // RemoteIpValve removes X-Forwarded-For when it has used every address in it
    ClientForwarding forwarded = ClientForwarding.of("198.18.0.1", List.of(), List.of(), true);
    assertEquals(Boolean.TRUE, forwarded.applied());
    assertNull(forwarded.header());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', value = {
      // Jetty keeps the headers: the address it applied is one of those listed
      "198.18.0.1 | 198.18.0.1 | | true",
      "198.18.0.1 | 198.18.0.1, 10.0.0.2 | | true",
      "10.0.0.2 | 198.18.0.1 ,10.0.0.2 | | true",
      "::ffff:198.18.0.1 | 198.18.0.1 | | true",
      "2001:db8::1 | [2001:DB8:0::1] | | true",
      // Not applied: the proxy's address
      "127.0.0.1 | 203.0.113.5 | | false",
      "127.0.0.1 | | for=203.0.113.5 | false",
      // Forwarded (RFC 7239), quoted, with a port, other parameters, several elements
      "203.0.113.5 | | for=203.0.113.5 | true",
      "203.0.113.5 | | For=\"203.0.113.5:4711\";proto=https | true",
      "2001:db8::1 | | for=\"[2001:db8::1]:4711\" | true",
      "203.0.113.5 | | proto=http;for=192.0.2.1, for=203.0.113.5 | true",
      "127.0.0.1 | | for=unknown | false",
      "127.0.0.1 | | by=127.0.0.1 | false",
      // Unknown: a public address may be a direct client that sent the header itself
      "198.51.100.5 | 10.0.0.2 | |",
      "198.51.100.5 | | for=203.0.113.5 |"})
  void comparesTheAddressWithThoseListed(String address, @Nullable String forwardedFor, @Nullable String forwarded,
      @Nullable Boolean applied) {
    ClientForwarding forwarding = ClientForwarding.of(address, forwardedFor != null ? List.of(forwardedFor) : List.of(),
        forwarded != null ? List.of(forwarded) : List.of(), false);
    assertEquals(applied, forwarding.applied(), address);
    assertEquals(forwardedFor != null ? "x-forwarded-for" : "forwarded", forwarding.header());
  }

  @Test
  void readsEveryValueOfAHeader() {
    assertEquals(Boolean.TRUE, ClientForwarding.of("10.0.0.2", List.of("198.18.0.1", "10.0.0.2"), List.of(), false).applied());
  }

}
