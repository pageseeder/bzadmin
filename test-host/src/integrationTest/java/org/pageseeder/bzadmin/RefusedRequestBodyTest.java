package org.pageseeder.bzadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * A request refused by the filter before its body was read gets the refusal, and the connection stays open,
 * however late the body arrives: the filter discards a body of up to 64 KiB (UnreadBody). Without it, Jetty 12
 * answers at once and closes the connection, and a body arriving after resets it, which can discard the response
 * before the client reads it.
 */
final class RefusedRequestBodyTest {

  private static final String FORM = "provider=ehcache2&manager=__DEFAULT__&cache=static-web-caching";

  private static final Pattern STATUS = Pattern.compile("^HTTP/1\\.1 (\\d{3}) ", Pattern.MULTILINE);

  /**
   * An anonymous operation: refused by the filter with 403, or 401 with the challenge of the fallback login.
   * The container's own constraint answers before the filter (CONTAINER), so it is not tested here.
   */
  @ParameterizedTest
  @EnumSource(value = HostExample.class, names = {"FILTER", "FALLBACK"})
  void refusesALateBodyAndKeepsTheConnection(HostExample example) throws Exception {
    try (BerliozHost host = BerliozHost.start(example);
         Socket socket = new Socket("127.0.0.1", host.plainPort())) {
      socket.setSoTimeout(10_000);
      OutputStream out = socket.getOutputStream();
      String target = host.contextPrefix() + "/bzadmin/api/cache/clear.xml";
      String headers = "Host: 127.0.0.1:" + host.plainPort() + "\r\nX-Requested-With: XMLHttpRequest\r\n";
      out.write(("POST " + target + " HTTP/1.1\r\n" + headers
          + "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + FORM.length() + "\r\n\r\n")
          .getBytes(StandardCharsets.ISO_8859_1));
      out.flush();
      // The body after the container has had the time to answer
      Thread.sleep(300);
      out.write(FORM.getBytes(StandardCharsets.ISO_8859_1));
      // A second request on the same connection, which then closes
      out.write(("GET " + target + " HTTP/1.1\r\n" + headers + "Connection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
      out.flush();
      String responses = new String(socket.getInputStream().readAllBytes(), StandardCharsets.ISO_8859_1);
      List<String> statuses = new ArrayList<>();
      Matcher status = STATUS.matcher(responses);
      while (status.find()) statuses.add(status.group(1));
      assertEquals(2, statuses.size(), example + ": " + responses);
      assertTrue(statuses.get(0).equals("401") || statuses.get(0).equals("403"), example + ": " + statuses);
      assertEquals(statuses.get(0), statuses.get(1), example + ": " + statuses);
    }
  }

}
