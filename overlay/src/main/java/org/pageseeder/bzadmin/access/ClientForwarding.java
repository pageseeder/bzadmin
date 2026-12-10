package org.pageseeder.bzadmin.access;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

import javax.servlet.http.HttpServletRequest;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.http.HttpHeaders;
import org.pageseeder.bzadmin.log.IpAddress;

/**
 * Whether the container applied the forwarded client address of an admin request: what {@link AdminFilter}
 * observed of the request, for the Security view ({@code docs/design/security.md}).
 *
 * <ul>
 *   <li>Tomcat's {@code RemoteIpValve} and {@code RemoteIpFilter} mark a request whose headers they applied
 *     with the attribute {@value #TOMCAT_FORWARDED}, and may remove {@code X-Forwarded-For}.</li>
 *   <li>Jetty's {@code ForwardedRequestCustomizer} keeps the headers: the address it applied is one of
 *     those they list.</li>
 * </ul>
 *
 * <p>The headers are sent by the client unless a proxy replaces them, so they are evidence only: a
 * client that connects directly can send its own, and a client can list the address of its proxy
 * to make a forwarding that was not applied look applied. A header that does not list the address
 * only shows that the forwarding was not applied when the address is internal, as a proxy's
 * usually is; otherwise it is unknown.
 *
 * <p>The addresses that the headers list are compared, never kept.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 * @since 0.14.2
 */
public final class ClientForwarding {

  /** The attribute with which Tomcat marks a request whose forwarded headers it applied. */
  static final String TOMCAT_FORWARDED = "org.apache.tomcat.request.forwarded";

  /** The address of the client as the container reports it. */
  private final String address;

  /** {@code x-forwarded-for} or {@code forwarded}: the header seen, {@code null} for none. */
  private final @Nullable String header;

  /** Whether the container applied the address forwarded, {@code null} when unknown. */
  private final @Nullable Boolean applied;

  private ClientForwarding(String address, @Nullable String header, @Nullable Boolean applied) {
    this.address = address;
    this.header = header;
    this.applied = applied;
  }

  /**
   * @param req The request, as the filter receives it.
   * @return what the request shows of its forwarding.
   */
  static ClientForwarding of(HttpServletRequest req) {
    return of(req.getRemoteAddr(), values(req, HttpHeaders.X_FORWARDED_FOR), values(req, HttpHeaders.FORWARDED),
        Boolean.TRUE.equals(req.getAttribute(TOMCAT_FORWARDED)));
  }

  /**
   * @param address      The address of the client as the container reports it.
   * @param forwardedFor The values of {@code X-Forwarded-For}.
   * @param forwarded    The values of {@code Forwarded}.
   * @param marked       Whether Tomcat marked the request as forwarded.
   * @return the forwarding of the request: applied when marked, or when the address is one of those
   *   listed; not applied when a header lists others only and the address is internal (a likely
   *   proxy); unknown otherwise, such as a client connecting directly with a header of its own.
   */
  static ClientForwarding of(@Nullable String address, List<String> forwardedFor, List<String> forwarded, boolean marked) {
    String remote = address != null ? address : "";
    @Nullable String header = header(forwardedFor, forwarded);
    @Nullable Boolean applied = null;
    if (marked) {
      applied = Boolean.TRUE;
    } else if (header != null) {
      List<String> listed = new ArrayList<>();
      addForwardedFor(forwardedFor, listed);
      addForwarded(forwarded, listed);
      if (listed(remote, listed)) applied = Boolean.TRUE;
      // Not listed: the proxy's address, unless the client is direct and sent the header itself
      else if (isInternal(remote)) applied = Boolean.FALSE;
    }
    return new ClientForwarding(remote, header, applied);
  }

  /**
   * @return {@code x-forwarded-for} or {@code forwarded}, the first header with values, {@code null} for none.
   */
  private static @Nullable String header(List<String> forwardedFor, List<String> forwarded) {
    if (!forwardedFor.isEmpty()) return "x-forwarded-for";
    if (!forwarded.isEmpty()) return "forwarded";
    return null;
  }

  /**
   * Adds the addresses that the values of {@code X-Forwarded-For} list.
   */
  private static void addForwardedFor(List<String> values, List<String> listed) {
    for (String value : values) {
      for (String item : value.split(",")) listed.add(item.trim());
    }
  }

  /**
   * Adds the addresses that the {@code for} parameters of the values of {@code Forwarded} list.
   */
  private static void addForwarded(List<String> values, List<String> listed) {
    for (String value : values) {
      for (String element : value.split(",")) {
        for (String pair : element.split(";")) {
          int equals = pair.indexOf('=');
          if (equals > 0 && "for".equals(pair.substring(0, equals).trim().toLowerCase(Locale.ROOT))) {
            listed.add(node(pair.substring(equals + 1).trim()));
          }
        }
      }
    }
  }

  /**
   * @return the address of a node of {@code Forwarded} (RFC 7239, 6), without its quotes and port.
   */
  private static String node(String value) {
    String node = value.length() > 1 && value.startsWith("\"") && value.endsWith("\"") ? value.substring(1, value.length() - 1) : value;
    if (node.startsWith("[")) {
      int end = node.indexOf(']');
      return end > 0 ? node.substring(1, end) : node;
    }
    int colon = node.indexOf(':');
    return colon > 0 && node.indexOf(':', colon + 1) < 0 ? node.substring(0, colon) : node;
  }

  /**
   * @return whether the address is one of those listed, as addresses when both parse.
   */
  private static boolean listed(String address, List<String> listed) {
    @Nullable IpAddress ip = IpAddress.parse(address);
    for (String item : listed) {
      if (item.equalsIgnoreCase(address)) return true;
      @Nullable IpAddress other = IpAddress.parse(item);
      if (ip != null && ip.equals(other)) return true;
    }
    return false;
  }

  private static List<String> values(HttpServletRequest req, String name) {
    Enumeration<String> values = req.getHeaders(name);
    return values != null ? Collections.list(values) : List.of();
  }

  /**
   * @return the address of the client as the container reports it.
   */
  public String address() {
    return this.address;
  }

  /**
   * @return whether the address is loopback, private or link-local, as a proxy's usually is.
   */
  public boolean internal() {
    return isInternal(this.address);
  }

  private static boolean isInternal(String address) {
    @Nullable IpAddress ip = IpAddress.parse(address);
    return ip != null && ip.isInternal();
  }

  /**
   * @return {@code x-forwarded-for} or {@code forwarded}, the header seen, or {@code null} for none.
   */
  public @Nullable String header() {
    return this.header;
  }

  /**
   * @return whether the container applied the forwarded address, {@code null} when it cannot be told.
   */
  public @Nullable Boolean applied() {
    return this.applied;
  }

}
