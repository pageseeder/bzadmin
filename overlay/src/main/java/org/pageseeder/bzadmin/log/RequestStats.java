package org.pageseeder.bzadmin.log;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;

/**
 * The counts of the requests of a request log that match a filter, and the most recent of them,
 * with bounded memory: each grouping tracks at most {@link #MAX_VALUES} values, and the rows kept
 * have at most a number of characters together. Nothing else of the lines is kept.
 */
final class RequestStats {

  /** The most distinct values tracked by each grouping. */
  static final int MAX_VALUES = 10_000;

  /** The hours shown: those of a day, from midnight, in the time zone of the hours. */
  static final int MAX_HOURS = 24;

  /** The most unrecognized lines kept, the first ones. */
  static final int MAX_UNRECOGNIZED = 5;

  /** The most characters kept of an unrecognized line. */
  static final int UNRECOGNIZED_LENGTH = 256;

  /** The most characters kept of the fields of a row, and of a User Agent counted. */
  static final int FIELD_LENGTH = 256;
  static final int TARGET_LENGTH = 2048;
  static final int REFERER_LENGTH = 1024;
  static final int AGENT_LENGTH = 512;

  /** The most characters kept of a path or a directory counted. */
  static final int PATH_LENGTH = 512;

  /** The most characters kept of a referrer counted. */
  static final int REFERER_COUNT_LENGTH = 512;

  private final RequestFilter filter;

  private final int maxRows;

  private final long maxRowChars;

  private long lines = 0;

  private long recognized = 0;

  /** The lines recognized in each format, whether they match or not. */
  private final Map<RequestLine.Format, Long> formats = new EnumMap<>(RequestLine.Format.class);

  private long matched = 0;

  private final List<Unrecognized> unrecognized = new ArrayList<>();

  /** The counts by status, from 0 to 999. */
  private final long[] statuses = new long[1000];

  final Counts ranges = new Counts();

  final Counts addresses = new Counts();

  final Counts agents = new Counts();

  /** The requests by group of their User Agent, such as {@code Chrome 120 on macOS}. */
  final Counts agentGroups = new Counts();

  /** The kind of each group of User Agents counted. */
  private final Map<String, AgentGroup.Kind> agentKinds = new HashMap<>();

  private final AgentGroup.Cache groups = new AgentGroup.Cache();

  /** The requests whose address is not an IP address, which are not in a range. */
  private long notIp = 0;

  /** The requests by the path of their target, without its query. */
  final Counts paths = new Counts();

  /** The requests by the first segment of their path, such as {@code /wp-admin/}. */
  final Counts directories = new Counts();

  /** The requests whose target is not a path, which are not in a directory. */
  private long notPath = 0;

  /** The requests by method, as logged; {@code -} for a request line without a method. */
  final Counts methods = new Counts();

  /** The requests by referrer, as logged; {@code -} for none. Only the lines in the extended format. */
  final Counts referers = new Counts();

  /** The requests by host of their referrer, such as {@code www.google.com}; {@code -} for none. */
  final Counts refererHosts = new Counts();

  /** The requests with an empty referrer ({@code ""}, not {@code -}), which are not counted by host. */
  private long emptyReferer = 0;

  /** The requests whose referrer is neither {@code -}, empty nor a URL with a host, which are not counted by host. */
  private long notUrl = 0;

  /** The time zone of the hours: that of the server, in which the log files are rotated and named. */
  private final ZoneId zone;

  /** The day of the hours shown when it has requests, such as the date in the name of the file. */
  private final @Nullable LocalDate day;

  /**
   * The counts by local hour in the zone (hours from the local epoch, so that the hour repeated when
   * clocks go back is counted once, under its local time): all requests, then those of the classes
   * {@code 2xx} to {@code 5xx}.
   */
  private final TreeMap<Long, long[]> hours = new TreeMap<>();

  /** The requests whose hour was not counted, when too many hours are tracked. */
  private long hoursDropped = 0;

  private @Nullable OffsetDateTime first;

  private @Nullable OffsetDateTime last;

  private final Deque<Row> rows = new ArrayDeque<>();

  private long rowChars = 0;

  /** The rows dropped to keep the characters of the rows within their limit. */
  private long rowsDropped = 0;

  /**
   * @param filter      The requests to count.
   * @param maxRows     The most rows to keep: the most recent requests that match.
   * @param maxRowChars The most characters of the rows kept together.
   */
  RequestStats(RequestFilter filter, int maxRows, long maxRowChars) {
    this(filter, maxRows, maxRowChars, ZoneOffset.UTC, null);
  }

  /**
   * @param filter      The requests to count.
   * @param maxRows     The most rows to keep: the most recent requests that match.
   * @param maxRowChars The most characters of the rows kept together.
   * @param zone        The time zone of the hours.
   * @param day         The day of the hours shown, when it has requests; otherwise, or when
   *                    {@code null}, the day of the last request in the zone.
   */
  RequestStats(RequestFilter filter, int maxRows, long maxRowChars, ZoneId zone, @Nullable LocalDate day) {
    this.filter = filter;
    this.maxRows = maxRows;
    this.maxRowChars = maxRowChars;
    this.zone = zone;
    this.day = day;
  }

  /**
   * Counts a line of the file.
   *
   * @param line The line, without its line feed.
   * @param cut  Whether the line was cut at its maximum length: it is not recognized.
   * @param n    The number of the line in the file (from 1), or 0 when unknown.
   */
  void add(String line, boolean cut, long n) {
    this.lines++;
    RequestLine request = cut ? null : RequestLine.parse(line);
    if (request == null) {
      if (this.unrecognized.size() < MAX_UNRECOGNIZED) this.unrecognized.add(new Unrecognized(n, cut(line, UNRECOGNIZED_LENGTH)));
      return;
    }
    this.recognized++;
    this.formats.merge(request.format(), 1L, Long::sum);
    if (!this.filter.matches(request)) return;
    this.matched++;
    this.statuses[request.status]++;
    countAddress(request.address);
    if (request.agent != null) countAgent(request.agent);
    if (request.referer != null) countReferer(request.referer);
    countPath(RequestFilter.path(request.target));
    this.methods.add(request.method != null ? cut(request.method, FIELD_LENGTH) : RequestFilter.NO_METHOD);
    if (request.time != null) countTime(request.time, request.status);
    keep(new Row(n, request));
  }

  private void countAddress(String address) {
    IpAddress ip = IpAddress.parse(address);
    if (ip != null) this.ranges.add(ip.range());
    else this.notIp++;
    this.addresses.add(cut(address, FIELD_LENGTH));
  }

  private void countPath(String path) {
    this.paths.add(cut(path, PATH_LENGTH));
    String directory = directory(path);
    if (directory != null) this.directories.add(cut(directory, PATH_LENGTH));
    else this.notPath++;
  }

  /**
   * @param path The path of a target.
   * @return its first segment with the slashes around it: {@code /wp-admin/} for
   *   {@code /wp-admin/login.php}; {@code /} for a path without a second slash; {@code null} when it
   *   does not start with a slash, such as {@code *} or an absolute URL.
   */
  static @Nullable String directory(String path) {
    if (path.isEmpty() || path.charAt(0) != '/') return null;
    int slash = path.indexOf('/', 1);
    return slash < 0 ? "/" : path.substring(0, slash + 1);
  }

  private void countReferer(String referer) {
    this.referers.add(cut(referer, REFERER_COUNT_LENGTH));
    String host = RequestFilter.refererHost(referer);
    if (host != null) this.refererHosts.add(cut(host, FIELD_LENGTH));
    else if (referer.isBlank()) this.emptyReferer++;
    else this.notUrl++;
  }

  private void countAgent(String agent) {
    this.agents.add(cut(agent, AGENT_LENGTH));
    AgentGroup group = this.groups.of(agent);
    if (this.agentGroups.add(group.label)) this.agentKinds.putIfAbsent(group.label, group.kind);
  }

  private void countTime(OffsetDateTime time, int status) {
    Instant instant = time.toInstant();
    if (this.first == null || instant.isBefore(this.first.toInstant())) this.first = time;
    if (this.last == null || !instant.isBefore(this.last.toInstant())) this.last = time;
    long hour = localHour(LocalDateTime.ofInstant(instant, this.zone));
    long[] count = this.hours.get(hour);
    if (count == null && this.hours.size() < MAX_VALUES) {
      count = new long[5];
      this.hours.put(hour, count);
    }
    if (count == null) {
      this.hoursDropped++;
      return;
    }
    count[0]++;
    int type = status / 100;
    if (type >= 2 && type <= 5) count[type - 1]++;
  }

  private void keep(Row row) {
    this.rows.addLast(row);
    this.rowChars += row.chars;
    while (this.rows.size() > this.maxRows || this.rowChars > this.maxRowChars && this.rows.size() > 1) {
      boolean forChars = this.rows.size() <= this.maxRows;
      this.rowChars -= this.rows.removeFirst().chars;
      if (forChars) this.rowsDropped++;
    }
  }

  static String cut(String value, int length) {
    if (value.length() <= length) return value;
    int end = length;
    if (Character.isHighSurrogate(value.charAt(end - 1))) end--;
    return value.substring(0, end) + '…';
  }

  long lines() {
    return this.lines;
  }

  long recognized() {
    return this.recognized;
  }

  /**
   * @return the lines recognized in each format found, whether they match or not, the most common format first.
   */
  List<Map.Entry<RequestLine.Format, Long>> formats() {
    List<Map.Entry<RequestLine.Format, Long>> sorted = new ArrayList<>(this.formats.entrySet());
    sorted.sort(Map.Entry.comparingByValue(Collections.reverseOrder()));
    return sorted;
  }

  long matched() {
    return this.matched;
  }

  List<Unrecognized> unrecognized() {
    return Collections.unmodifiableList(this.unrecognized);
  }

  /**
   * @return the count of each status, from 0 to 999.
   */
  long[] statuses() {
    return this.statuses.clone();
  }

  /** @return the kind of a group of User Agents counted, {@code other} when not known. */
  AgentGroup.Kind agentKind(String group) {
    return this.agentKinds.getOrDefault(group, AgentGroup.Kind.OTHER);
  }

  long notIp() {
    return this.notIp;
  }

  long notPath() {
    return this.notPath;
  }

  long emptyReferer() {
    return this.emptyReferer;
  }

  long notUrl() {
    return this.notUrl;
  }

  @Nullable OffsetDateTime first() {
    return this.first;
  }

  @Nullable OffsetDateTime last() {
    return this.last;
  }

  ZoneId zone() {
    return this.zone;
  }

  /**
   * @return the day of the hours shown: the given day when it has requests, otherwise the day of the
   *   last request in the zone; {@code null} without a request with a time.
   */
  @Nullable LocalDate hoursDay() {
    if (this.hours.isEmpty()) return null;
    if (this.day != null) {
      long start = localHour(this.day.atStartOfDay());
      if (!this.hours.subMap(start, start + MAX_HOURS).isEmpty()) return this.day;
    }
    return localTime(this.hours.lastKey()).toLocalDate();
  }

  /**
   * @return the counts of the {@link #MAX_HOURS} hours of {@link #hoursDay()} in the zone, from
   *   midnight, every hour included (as {@code [local hour from the epoch, count, 2xx, 3xx, 4xx, 5xx]});
   *   none without a request with a time. The hour skipped when clocks go forward has no request; the hour repeated
   *   when they go back counts both.
   */
  List<long[]> hours() {
    List<long[]> shownHours = new ArrayList<>();
    LocalDate shown = hoursDay();
    if (shown == null) return shownHours;
    long start = localHour(shown.atStartOfDay());
    for (long hour = start; hour < start + MAX_HOURS; hour++) {
      long[] count = this.hours.get(hour);
      long[] counts = new long[6];
      counts[0] = hour;
      if (count != null) System.arraycopy(count, 0, counts, 1, 5);
      shownHours.add(counts);
    }
    return shownHours;
  }

  /**
   * @return the requests with a time outside the hours of {@link #hours()}, before or after them, or
   *   not counted because too many hours are tracked.
   */
  long hoursOutside() {
    LocalDate shown = hoursDay();
    if (shown == null) return this.hoursDropped;
    long start = localHour(shown.atStartOfDay());
    long outside = this.hoursDropped;
    for (long[] count : this.hours.headMap(start).values()) outside += count[0];
    for (long[] count : this.hours.tailMap(start + MAX_HOURS).values()) outside += count[0];
    return outside;
  }

  /** @return the local time of a local hour from the epoch, as returned by {@link #hours()}. */
  static LocalDateTime localTime(long hour) {
    return LocalDateTime.ofEpochSecond(hour * 3600, 0, ZoneOffset.UTC);
  }

  private static long localHour(LocalDateTime time) {
    return Math.floorDiv(time.toEpochSecond(ZoneOffset.UTC), 3600);
  }

  /**
   * @return the rows kept, oldest first.
   */
  List<Row> rows() {
    return new ArrayList<>(this.rows);
  }

  /**
   * @return the rows dropped to keep the characters of the rows within their limit, not for their number.
   */
  long rowsDropped() {
    return this.rowsDropped;
  }

  int maxRows() {
    return this.maxRows;
  }

  /**
   * Counts by value, for at most {@link #MAX_VALUES} distinct values: the others are only counted together.
   */
  static final class Counts {

    private final Map<String, long[]> values = new HashMap<>();

    private long total = 0;

    /** The requests whose value was not tracked. */
    private long untracked = 0;

    /** @return whether the value is tracked. */
    boolean add(String value) {
      this.total++;
      long[] count = this.values.get(value);
      if (count != null) count[0]++;
      else if (this.values.size() < MAX_VALUES) this.values.put(value, new long[]{1});
      else {
        this.untracked++;
        return false;
      }
      return true;
    }

    /**
     * @return whether some values were not tracked: the counts of the values tracked are then lower bounds.
     */
    boolean overflow() {
      return this.untracked > 0;
    }

    long total() {
      return this.total;
    }

    /**
     * @return the values with the largest counts, largest first, then by value.
     */
    List<Map.Entry<String, Long>> top(int count) {
      List<Map.Entry<String, Long>> all = new ArrayList<>(this.values.size());
      for (Map.Entry<String, long[]> e : this.values.entrySet()) all.add(Map.entry(e.getKey(), e.getValue()[0]));
      all.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : Long.compare(b.getValue(), a.getValue()));
      return all.subList(0, Math.min(count, all.size()));
    }

    /**
     * @return the number of distinct values tracked.
     */
    int distinct() {
      return this.values.size();
    }
  }

  /**
   * A line that is not a request, as it starts.
   */
  static final class Unrecognized {

    final long n;

    final String text;

    Unrecognized(long n, String text) {
      this.n = n;
      this.text = text;
    }
  }

  /**
   * A request kept, with its fields cut: it holds no reference to the line.
   */
  static final class Row {

    final long n;

    final String address;

    final String user;

    final @Nullable OffsetDateTime time;

    final @Nullable String method;

    final String target;

    final @Nullable String protocol;

    final int status;

    final long bytes;

    final @Nullable String referer;

    final @Nullable String agent;

    /** The fields cut: {@code address}, {@code user}, {@code target}, {@code referer}, {@code agent}. */
    final List<String> cut = new ArrayList<>(2);

    /** The characters of the row, for the limit of the rows kept. */
    final long chars;

    Row(long n, RequestLine request) {
      this.n = n;
      this.address = cut("address", request.address, FIELD_LENGTH);
      this.user = cut("user", request.user, FIELD_LENGTH);
      this.time = request.time;
      this.method = request.method != null ? RequestStats.cut(request.method, FIELD_LENGTH) : null;
      this.target = cut("target", request.target, TARGET_LENGTH);
      this.protocol = request.protocol != null ? RequestStats.cut(request.protocol, FIELD_LENGTH) : null;
      this.status = request.status;
      this.bytes = request.bytes;
      this.referer = request.referer != null ? cut("referer", request.referer, REFERER_LENGTH) : null;
      this.agent = request.agent != null ? cut("agent", request.agent, AGENT_LENGTH) : null;
      // The fixed fields (time, status, bytes) and the markup around the values
      long total = 64L + this.address.length() + this.user.length() + this.target.length();
      if (this.method != null) total += this.method.length();
      if (this.protocol != null) total += this.protocol.length();
      if (this.referer != null) total += this.referer.length();
      if (this.agent != null) total += this.agent.length();
      this.chars = total;
    }

    private String cut(String field, String value, int length) {
      if (value.length() > length) this.cut.add(field);
      return RequestStats.cut(value, length);
    }
  }

}
