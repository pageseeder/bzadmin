package org.pageseeder.bzadmin.log;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.jspecify.annotations.Nullable;

/**
 * The filters of the requests of a request log: by status, client address, User Agent, group of
 * User Agent ({@link AgentGroup}) and path. A request matches when it matches every filter given.
 */
final class RequestFilter {

  /** The most statuses and classes in the status filter. */
  static final int MAX_STATUSES = 16;

  /** The most characters of the User Agent filter. */
  static final int MAX_AGENT = 256;

  /** The most characters of the address filter. */
  private static final int MAX_IP = 64;

  /** The most characters of the path filter. */
  static final int MAX_PATH = 1024;

  /** A filter that every request matches. */
  static final RequestFilter NONE = new RequestFilter(null, null, null, null, null);

  /** The status filter as given, normalized, or {@code null}. */
  private final @Nullable String status;

  /** Whether each status from 0 to 999 matches, or {@code null} for any. */
  private final boolean @Nullable [] statuses;

  private final @Nullable String ip;

  private final @Nullable IpAddress address;

  private final int prefix;

  private final @Nullable String agent;

  /** The User Agent filter in lower case. */
  private final @Nullable String agentLower;

  /** The group of User Agent, as labelled by {@link AgentGroup}. */
  private final @Nullable String group;

  private final AgentGroup.Cache groups = new AgentGroup.Cache();

  /** The path filter as given, with its {@code *} when it has one. */
  private final @Nullable String path;

  /** The path to match, or its start when the filter ends with {@code *}. */
  private final @Nullable String pathMatch;

  /** Whether the filter ends with {@code *}: paths that start with {@link #pathMatch} match. */
  private final boolean pathPrefix;

  private RequestFilter(@Nullable String status, @Nullable String ip, @Nullable String agent, @Nullable String group,
      @Nullable String path) {
    this.status = status;
    this.statuses = status != null ? statuses(status) : null;
    this.ip = ip;
    if (ip != null) {
      int slash = ip.indexOf('/');
      IpAddress parsed = IpAddress.parse(slash < 0 ? ip : ip.substring(0, slash));
      if (parsed == null) throw new Invalid("ip");
      this.address = parsed;
      this.prefix = slash < 0 ? parsed.bits() : rangePrefix(ip, slash, parsed);
    } else {
      this.address = null;
      this.prefix = 0;
    }
    this.agent = agent;
    this.agentLower = agent != null ? agent.toLowerCase(Locale.ROOT) : null;
    this.group = group;
    this.path = path;
    this.pathPrefix = path != null && path.endsWith("*");
    this.pathMatch = path != null && this.pathPrefix ? path.substring(0, path.length() - 1) : path;
  }

  /**
   * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
   * @param ip     A client address, or a range in CIDR notation.
   * @param agent  Text that the User Agent contains, ignoring case.
   * @return the filter; a blank parameter is no filter.
   * @throws Invalid if a parameter is not valid.
   */
  static RequestFilter of(@Nullable String status, @Nullable String ip, @Nullable String agent) {
    return of(status, ip, agent, null);
  }

  /**
   * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
   * @param ip     A client address, or a range in CIDR notation.
   * @param agent  Text that the User Agent contains, ignoring case.
   * @param group  The group of the User Agent, as labelled by {@link AgentGroup}, ignoring case.
   * @return the filter; a blank parameter is no filter.
   * @throws Invalid if a parameter is not valid.
   */
  static RequestFilter of(@Nullable String status, @Nullable String ip, @Nullable String agent, @Nullable String group) {
    return of(status, ip, agent, group, null);
  }

  /**
   * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
   * @param ip     A client address, or a range in CIDR notation.
   * @param agent  Text that the User Agent contains, ignoring case.
   * @param group  The group of the User Agent, as labelled by {@link AgentGroup}, ignoring case.
   * @param path   The path of the target, as logged and without its query: {@code /index.html}; or,
   *               ending with {@code *}, the start of the paths: {@code /wp-admin/*}.
   * @return the filter; a blank parameter is no filter.
   * @throws Invalid if a parameter is not valid.
   */
  static RequestFilter of(@Nullable String status, @Nullable String ip, @Nullable String agent, @Nullable String group,
      @Nullable String path) {
    String s = blank(status) ? null : status.trim().toLowerCase(Locale.ROOT).replace(" ", "");
    String i = blank(ip) ? null : ip.trim();
    if (i != null && i.length() > MAX_IP) throw new Invalid("ip");
    String a = blank(agent) ? null : agent.trim();
    if (a != null && a.length() > MAX_AGENT) throw new Invalid("agent");
    String g = blank(group) ? null : group.trim();
    if (g != null && g.length() > MAX_AGENT) throw new Invalid("agent-group");
    String p = blank(path) ? null : path.trim();
    if (p != null && p.length() > MAX_PATH) throw new Invalid("path");
    return s == null && i == null && a == null && g == null && p == null ? NONE : new RequestFilter(s, i, a, g, p);
  }

  private static boolean blank(@Nullable String value) {
    return value == null || value.trim().isEmpty();
  }

  boolean matches(RequestLine request) {
    if (this.statuses != null && !this.statuses[request.status]) return false;
    if (this.address != null) {
      IpAddress client = IpAddress.parse(request.address);
      if (client == null || !client.samePrefix(this.address, this.prefix)) return false;
    }
    if (this.agentLower != null
        && (request.agent == null || !request.agent.toLowerCase(Locale.ROOT).contains(this.agentLower))) return false;
    if (this.pathMatch != null) {
      String p = path(request.target);
      if (this.pathPrefix ? !p.startsWith(this.pathMatch) : !p.equals(this.pathMatch)) return false;
    }
    if (this.group != null) {
      return request.agent != null && this.groups.of(request.agent).label.equalsIgnoreCase(this.group);
    }
    return true;
  }

  /**
   * @param target The target of a request, as logged.
   * @return its path: the target up to its first {@code ?}, without decoding or normalizing it.
   */
  static String path(String target) {
    int query = target.indexOf('?');
    return query < 0 ? target : target.substring(0, query);
  }

  /**
   * @return whether no filter is given.
   */
  boolean isEmpty() {
    return this.statuses == null && this.address == null && this.agent == null && this.group == null && this.path == null;
  }

  @Nullable String status() {
    return this.status;
  }

  @Nullable String ip() {
    return this.ip;
  }

  @Nullable String agent() {
    return this.agent;
  }

  @Nullable String agentGroup() {
    return this.group;
  }

  @Nullable String path() {
    return this.path;
  }

  private static boolean[] statuses(String filter) {
    boolean[] statuses = new boolean[1000];
    String[] values = filter.split(",", -1);
    if (values.length > MAX_STATUSES) throw new Invalid("status");
    for (String value : values) {
      if (value.length() != 3) throw new Invalid("status");
      if (value.endsWith("xx")) {
        int c = statusClass(value);
        Arrays.fill(statuses, c * 100, c * 100 + 100, true);
      } else {
        statuses[statusCode(value)] = true;
      }
    }
    return statuses;
  }

  /**
   * @param value A class of status: {@code 4xx}.
   * @return the class, from 1 to 9.
   */
  private static int statusClass(String value) {
    int c = value.charAt(0) - '0';
    if (c < 1 || c > 9) throw new Invalid("status");
    return c;
  }

  /**
   * @param value Three digits.
   * @return the status.
   */
  private static int statusCode(String value) {
    int s = 0;
    for (int i = 0; i < 3; i++) {
      char c = value.charAt(i);
      if (c < '0' || c > '9') throw new Invalid("status");
      s = s * 10 + (c - '0');
    }
    return s;
  }

  /**
   * @param ip      A range in CIDR notation.
   * @param slash   The index of the slash.
   * @param address The address before the slash.
   * @return the length of the prefix of the range.
   * @throws Invalid if it is not a length for the address.
   */
  private static int rangePrefix(String ip, int slash, IpAddress address) {
    int length = parsePrefix(ip.substring(slash + 1));
    // An IPv4-mapped IPv6 range is an IPv4 range
    if (address.isIpv4() && ip.indexOf(':') >= 0) length -= 96;
    if (length < 0 || length > address.bits()) throw new Invalid("ip");
    return length;
  }

  private static int parsePrefix(String text) {
    if (text.isEmpty() || text.length() > 3) return -1;
    int value = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c < '0' || c > '9') return -1;
      value = value * 10 + (c - '0');
    }
    return value;
  }

  /**
   * @return the parameters given, for the output.
   */
  List<String[]> parameters() {
    List<String[]> parameters = new ArrayList<>();
    if (this.status != null) parameters.add(new String[]{"status", this.status});
    if (this.ip != null) parameters.add(new String[]{"ip", this.ip});
    if (this.path != null) parameters.add(new String[]{"path", this.path});
    if (this.agent != null) parameters.add(new String[]{"agent", this.agent});
    if (this.group != null) parameters.add(new String[]{"agent-group", this.group});
    return parameters;
  }

  /**
   * Thrown when a parameter of the filter is not valid.
   */
  static final class Invalid extends IllegalArgumentException {

    private static final long serialVersionUID = 1L;

    private final String parameter;

    Invalid(String parameter) {
      super("Invalid filter: " + parameter);
      this.parameter = parameter;
    }

    String parameter() {
      return this.parameter;
    }
  }

}
