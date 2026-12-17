package org.pageseeder.bzadmin.log;

import java.util.ArrayList;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.jspecify.annotations.Nullable;

/**
 * The filters of the requests of a request log: by status, client address, User Agent, group of
 * User Agent ({@link AgentGroup}), path, method, hour, referrer and host of the referrer. A request
 * matches when it matches every filter given.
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

  /** The most methods in the method filter. */
  static final int MAX_METHODS = 16;

  /** The most characters of the method filter. */
  static final int MAX_METHOD = 256;

  /** The most characters of the referrer filter. */
  static final int MAX_REFERER = 1024;

  /** The most characters of the filter by host of the referrer. */
  static final int MAX_REFERER_HOST = 256;

  /** The method filter for a request line without a method. */
  static final String NO_METHOD = "-";

  /** The referrer logged, and the host of the referrer counted, for a request without a referrer. */
  static final String NO_REFERER = "-";

  /** A filter that every request matches. */
  static final RequestFilter NONE = new RequestFilter(new Builder());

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

  /** The path filter, or {@code null}. */
  private final @Nullable Wildcard path;

  /** The method filter as given, normalized: in upper case, without spaces. */
  private final @Nullable String method;

  /** The methods that match, in upper case, {@link #NO_METHOD} for none; {@code null} for any. */
  private final @Nullable Set<String> methods;

  /** The hour of the requests, from 0 to 23, in {@link #zone}; -1 for any. */
  private final int hour;

  /** The time zone of the hour: that of the hours counted, the server's. */
  private final ZoneId zone;

  /** The referrer filter, or {@code null}. */
  private final @Nullable Wildcard referer;

  /** The host of the referrer, in lower case; {@code -} for no referrer. */
  private final @Nullable String refererHost;

  private RequestFilter(Builder builder) {
    this.status = builder.status;
    this.statuses = builder.statuses;
    this.ip = builder.ip;
    this.address = builder.address;
    this.prefix = builder.prefix;
    this.agent = builder.agent;
    this.agentLower = builder.agent != null ? builder.agent.toLowerCase(Locale.ROOT) : null;
    this.group = builder.group;
    this.path = builder.path;
    this.method = builder.method;
    this.methods = builder.methods;
    this.hour = builder.hour;
    this.zone = builder.zone;
    this.referer = builder.referer;
    this.refererHost = builder.refererHost;
  }

  /** @return a builder of a filter; a blank parameter given to it is no filter. */
  static Builder builder() {
    return new Builder();
  }

  /**
   * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
   * @param ip     A client address, or a range in CIDR notation.
   * @param agent  Text that the User Agent contains, ignoring case.
   * @return the filter; a blank parameter is no filter.
   * @throws Invalid if a parameter is not valid.
   */
  static RequestFilter of(@Nullable String status, @Nullable String ip, @Nullable String agent) {
    return builder().status(status).ip(ip).agent(agent).build();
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
    return builder().status(status).ip(ip).agent(agent).agentGroup(group).build();
  }

  /**
   * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
   * @param ip     A client address, or a range in CIDR notation.
   * @param agent  Text that the User Agent contains, ignoring case.
   * @param group  The group of the User Agent, as labelled by {@link AgentGroup}, ignoring case.
   * @param path   The path of the target, as logged and without its query: {@code /index.html}; with
   *               a {@code *} at its end, its start or both, the start, the end or a part of the paths:
   *               {@code /wp-admin/*}, {@code *.php}, {@code *login*}.
   * @return the filter; a blank parameter is no filter.
   * @throws Invalid if a parameter is not valid.
   */
  static RequestFilter of(@Nullable String status, @Nullable String ip, @Nullable String agent, @Nullable String group,
      @Nullable String path) {
    return builder().status(status).ip(ip).agent(agent).agentGroup(group).path(path).build();
  }

  /**
   * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
   * @param ip     A client address, or a range in CIDR notation.
   * @param agent  Text that the User Agent contains, ignoring case.
   * @param group  The group of the User Agent, as labelled by {@link AgentGroup}, ignoring case.
   * @param path   The path of the target, as logged and without its query: {@code /index.html}; with
   *               a {@code *} at its end, its start or both, the start, the end or a part of the paths:
   *               {@code /wp-admin/*}, {@code *.php}, {@code *login*}.
   * @param method Methods, comma-separated, ignoring case: {@code POST}, {@code GET,HEAD}; {@code -}
   *               for a request line without a method.
   * @return the filter; a blank parameter is no filter.
   * @throws Invalid if a parameter is not valid.
   */
  static RequestFilter of(@Nullable String status, @Nullable String ip, @Nullable String agent, @Nullable String group,
      @Nullable String path, @Nullable String method) {
    return builder().status(status).ip(ip).agent(agent).agentGroup(group).path(path).method(method).build();
  }

  private static boolean blank(@Nullable String value) {
    return value == null || value.trim().isEmpty();
  }

  boolean matches(RequestLine request) {
    // The group last: the slowest to match
    return matchesStatus(request) && matchesAddress(request) && matchesAgent(request) && matchesMethod(request)
        && matchesHour(request) && matchesPath(request) && matchesReferer(request) && matchesGroup(request);
  }

  private boolean matchesStatus(RequestLine request) {
    return this.statuses == null || this.statuses[request.status];
  }

  private boolean matchesAddress(RequestLine request) {
    if (this.address == null) return true;
    IpAddress client = IpAddress.parse(request.address);
    return client != null && client.samePrefix(this.address, this.prefix);
  }

  private boolean matchesAgent(RequestLine request) {
    return this.agentLower == null || (request.agent != null && request.agent.toLowerCase(Locale.ROOT).contains(this.agentLower));
  }

  private boolean matchesMethod(RequestLine request) {
    return this.methods == null || this.methods.contains(request.method != null ? request.method.toUpperCase(Locale.ROOT) : NO_METHOD);
  }

  private boolean matchesHour(RequestLine request) {
    // A time that does not parse is not in an hour; the hour repeated when clocks go back is the hour twice
    return this.hour < 0 || (request.time != null && request.time.atZoneSameInstant(this.zone).getHour() == this.hour);
  }

  private boolean matchesPath(RequestLine request) {
    return this.path == null || this.path.matches(path(request.target));
  }

  private boolean matchesReferer(RequestLine request) {
    // A line without a referrer (the NCSA format) matches no referrer filter
    if (this.referer != null && (request.referer == null || !this.referer.matches(request.referer))) return false;
    return this.refererHost == null || (request.referer != null && this.refererHost.equals(refererHost(request.referer)));
  }

  private boolean matchesGroup(RequestLine request) {
    return this.group == null || (request.agent != null && this.groups.of(request.agent).label.equalsIgnoreCase(this.group));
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
   * @param referer The referrer of a request, as logged.
   * @return {@code -} for {@code -} (no referrer); the host of a URL with an authority
   *   ({@code scheme://host/…}), in lower case, without user information or port: {@code www.google.com}
   *   for {@code https://www.Google.com:443/search?q=x}, an IPv6 address with its brackets;
   *   {@code null} for anything else, which has no host.
   */
  static @Nullable String refererHost(String referer) {
    if (NO_REFERER.equals(referer)) return NO_REFERER;
    int colon = referer.indexOf("://");
    if (colon <= 0 || !isScheme(referer, colon)) return null;
    int start = colon + 3;
    int end = start;
    while (end < referer.length() && "/?#".indexOf(referer.charAt(end)) < 0) end++;
    String authority = referer.substring(start, end);
    authority = authority.substring(authority.lastIndexOf('@') + 1);
    String host;
    if (authority.startsWith("[")) {
      int bracket = authority.indexOf(']');
      if (bracket < 0) return null;
      host = authority.substring(0, bracket + 1);
    } else {
      int port = authority.indexOf(':');
      host = port < 0 ? authority : authority.substring(0, port);
    }
    return host.isEmpty() ? null : host.toLowerCase(Locale.ROOT);
  }

  /** @return whether the text up to the end is a URI scheme: a letter, then letters, digits, {@code +}, {@code -} or {@code .}. */
  private static boolean isScheme(String text, int end) {
    for (int i = 0; i < end; i++) {
      char c = text.charAt(i);
      boolean letter = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
      if (!letter && (i == 0 || !((c >= '0' && c <= '9') || c == '+' || c == '-' || c == '.'))) return false;
    }
    return true;
  }

  /**
   * @return whether no filter is given.
   */
  boolean isEmpty() {
    return this.statuses == null && this.address == null && this.agent == null && this.group == null && this.path == null
        && this.methods == null && this.hour < 0 && this.referer == null && this.refererHost == null;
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
    return this.path != null ? this.path.text : null;
  }

  @Nullable String method() {
    return this.method;
  }

  @Nullable String referer() {
    return this.referer != null ? this.referer.text : null;
  }

  @Nullable String refererHost() {
    return this.refererHost;
  }

  /** @return the hour, from 0 to 23; -1 for any. */
  int hour() {
    return this.hour;
  }

  /**
   * @return the parameters given, for the output.
   */
  List<String[]> parameters() {
    List<String[]> parameters = new ArrayList<>();
    if (this.status != null) parameters.add(new String[]{"status", this.status});
    if (this.ip != null) parameters.add(new String[]{"ip", this.ip});
    if (this.path != null) parameters.add(new String[]{"path", this.path.text});
    if (this.method != null) parameters.add(new String[]{"method", this.method});
    if (this.hour >= 0) parameters.add(new String[]{"hour", Integer.toString(this.hour)});
    if (this.agent != null) parameters.add(new String[]{"agent", this.agent});
    if (this.group != null) parameters.add(new String[]{"agent-group", this.group});
    if (this.refererHost != null) parameters.add(new String[]{"referer-host", this.refererHost});
    if (this.referer != null) parameters.add(new String[]{"referer", this.referer.text});
    return parameters;
  }

  /**
   * Builds a filter: each parameter is checked when it is given; a blank parameter is no filter.
   */
  static final class Builder {

    private @Nullable String status;

    private boolean @Nullable [] statuses;

    private @Nullable String ip;

    private @Nullable IpAddress address;

    private int prefix;

    private @Nullable String agent;

    private @Nullable String group;

    private @Nullable Wildcard path;

    private @Nullable String method;

    private @Nullable Set<String> methods;

    private int hour = -1;

    private ZoneId zone = ZoneOffset.UTC;

    private @Nullable Wildcard referer;

    private @Nullable String refererHost;

    private Builder() {
    }

    /**
     * @param status Status codes or classes, comma-separated: {@code 404}, {@code 4xx,500}.
     * @throws Invalid if it is not valid.
     */
    Builder status(@Nullable String status) {
      this.status = blank(status) ? null : status.trim().toLowerCase(Locale.ROOT).replace(" ", "");
      this.statuses = this.status != null ? statuses(this.status) : null;
      return this;
    }

    /**
     * @param ip A client address, or a range in CIDR notation.
     * @throws Invalid if it is not valid.
     */
    Builder ip(@Nullable String ip) {
      this.ip = trimmed(ip, MAX_IP, "ip");
      this.address = null;
      this.prefix = 0;
      if (this.ip != null) {
        int slash = this.ip.indexOf('/');
        IpAddress parsed = IpAddress.parse(slash < 0 ? this.ip : this.ip.substring(0, slash));
        if (parsed == null) throw new Invalid("ip");
        this.address = parsed;
        this.prefix = slash < 0 ? parsed.bits() : rangePrefix(this.ip, slash, parsed);
      }
      return this;
    }

    /**
     * @param agent Text that the User Agent contains, ignoring case.
     * @throws Invalid if it is too long.
     */
    Builder agent(@Nullable String agent) {
      this.agent = trimmed(agent, MAX_AGENT, "agent");
      return this;
    }

    /**
     * @param group The group of the User Agent, as labelled by {@link AgentGroup}, ignoring case.
     * @throws Invalid if it is too long.
     */
    Builder agentGroup(@Nullable String group) {
      this.group = trimmed(group, MAX_AGENT, "agent-group");
      return this;
    }

    /**
     * @param path The path of the target, as logged and without its query: {@code /index.html}; with
     *             a {@code *} at its end, its start or both, the start, the end or a part of the paths:
     *             {@code /wp-admin/*}, {@code *.php}, {@code *login*}.
     * @throws Invalid if it is too long.
     */
    Builder path(@Nullable String path) {
      this.path = Wildcard.of(trimmed(path, MAX_PATH, "path"));
      return this;
    }

    /**
     * @param method Methods, comma-separated, ignoring case: {@code POST}, {@code GET,HEAD}; {@code -}
     *               for a request line without a method.
     * @throws Invalid if it is not valid.
     */
    Builder method(@Nullable String method) {
      this.method = blank(method) ? null : method.trim().toUpperCase(Locale.ROOT).replace(" ", "");
      if (this.method != null && this.method.length() > MAX_METHOD) throw new Invalid("method");
      this.methods = this.method != null ? methods(this.method) : null;
      return this;
    }

    /**
     * @param hour The hour of the requests in the zone of the hour, from {@code 0} to {@code 23}, on any day.
     * @throws Invalid if it is not valid.
     */
    Builder hour(@Nullable String hour) {
      this.hour = blank(hour) ? -1 : parseHour(hour.trim());
      return this;
    }

    /** @param zone The time zone of the hour: that of the hours counted; UTC by default. */
    Builder zone(ZoneId zone) {
      this.zone = zone;
      return this;
    }

    /**
     * @param referer The referrer, as logged: {@code https://example.org/a}; with a {@code *} at its
     *                end, its start or both, the start, the end or a part of the referrers:
     *                {@code https://example.org/*}; {@code -} for none.
     * @throws Invalid if it is too long.
     */
    Builder referer(@Nullable String referer) {
      this.referer = Wildcard.of(trimmed(referer, MAX_REFERER, "referer"));
      return this;
    }

    /**
     * @param refererHost The host of the referrer, ignoring case: {@code www.google.com}; {@code -} for none.
     * @throws Invalid if it is too long.
     */
    Builder refererHost(@Nullable String refererHost) {
      String host = trimmed(refererHost, MAX_REFERER_HOST, "referer-host");
      this.refererHost = host != null ? host.toLowerCase(Locale.ROOT) : null;
      return this;
    }

    /** @return the filter; {@link #NONE} when no filter is given. */
    RequestFilter build() {
      RequestFilter filter = new RequestFilter(this);
      return filter.isEmpty() ? NONE : filter;
    }

    /**
     * @param value One or two digits.
     * @return the hour, from 0 to 23.
     * @throws Invalid otherwise.
     */
    private static int parseHour(String value) {
      if (value.isEmpty() || value.length() > 2) throw new Invalid("hour");
      int h = 0;
      for (int i = 0; i < value.length(); i++) {
        char c = value.charAt(i);
        if (c < '0' || c > '9') throw new Invalid("hour");
        h = h * 10 + (c - '0');
      }
      if (h > 23) throw new Invalid("hour");
      return h;
    }

    /**
     * @param value     A parameter.
     * @param max       The most characters of the parameter, trimmed.
     * @param parameter The name of the parameter, if it is not valid.
     * @return the parameter trimmed; {@code null} if it is blank.
     * @throws Invalid if it is longer than the most characters.
     */
    private static @Nullable String trimmed(@Nullable String value, int max, String parameter) {
      if (blank(value)) return null;
      String trimmed = value.trim();
      if (trimmed.length() > max) throw new Invalid(parameter);
      return trimmed;
    }

    /**
     * @param filter Methods, comma-separated, in upper case: {@code GET,HEAD}, {@code -}.
     * @return the methods.
     * @throws Invalid unless each is letters, or {@code -}.
     */
    private static Set<String> methods(String filter) {
      String[] values = filter.split(",", -1);
      if (values.length > MAX_METHODS) throw new Invalid("method");
      Set<String> methods = new HashSet<>();
      for (String value : values) {
        if (!NO_METHOD.equals(value) && !isMethod(value)) throw new Invalid("method");
        methods.add(value);
      }
      return methods;
    }

    /** @return whether the value is letters only, as the method of a request line ({@link RequestLine}). */
    private static boolean isMethod(String value) {
      if (value.isEmpty()) return false;
      for (int i = 0; i < value.length(); i++) {
        char c = value.charAt(i);
        if (c < 'A' || c > 'Z') return false;
      }
      return true;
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
  }

  /**
   * Text to match exactly; or, with a {@code *} at its end, its start or both, the start, the end or
   * a part of the text to match. A {@code *} elsewhere is not a wildcard.
   */
  private static final class Wildcard {

    /** The filter as given, with its {@code *} when it has any. */
    private final String text;

    /** The filter without the {@code *} at its start and its end. */
    private final String match;

    /** Whether the filter starts with {@code *}: any text may come before {@link #match}. */
    private final boolean anyBefore;

    /** Whether the filter ends with {@code *}: any text may come after {@link #match}. */
    private final boolean anyAfter;

    private Wildcard(String text) {
      this.text = text;
      this.anyAfter = text.endsWith("*");
      // The '*' of a filter that is only "*" is the one at its end
      this.anyBefore = text.length() > 1 && text.startsWith("*");
      this.match = text.substring(this.anyBefore ? 1 : 0, text.length() - (this.anyAfter ? 1 : 0));
    }

    static @Nullable Wildcard of(@Nullable String text) {
      return text != null ? new Wildcard(text) : null;
    }

    boolean matches(String value) {
      if (this.anyBefore) return this.anyAfter ? value.contains(this.match) : value.endsWith(this.match);
      return this.anyAfter ? value.startsWith(this.match) : value.equals(this.match);
    }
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
