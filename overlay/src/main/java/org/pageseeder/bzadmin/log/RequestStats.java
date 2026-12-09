package org.pageseeder.bzadmin.log;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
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

  /** The most hours shown, ending with the hour of the last request. */
  static final int MAX_HOURS = 48;

  /** The most unrecognized lines kept, the first ones. */
  static final int MAX_UNRECOGNIZED = 5;

  /** The most characters kept of an unrecognized line. */
  static final int UNRECOGNIZED_LENGTH = 256;

  /** The most characters kept of the fields of a row, and of a User Agent counted. */
  static final int FIELD_LENGTH = 256;
  static final int TARGET_LENGTH = 2048;
  static final int REFERER_LENGTH = 1024;
  static final int AGENT_LENGTH = 512;

  private final RequestFilter filter;

  private final int maxRows;

  private final long maxRowChars;

  private long lines = 0;

  private long recognized = 0;

  private long matched = 0;

  private final List<Unrecognized> unrecognized = new ArrayList<>();

  /** The counts by status, from 0 to 999. */
  private final long[] statuses = new long[1000];

  final Counts ranges = new Counts();

  final Counts addresses = new Counts();

  final Counts agents = new Counts();

  /** The requests whose address is not an IP address, which are not in a range. */
  private long notIp = 0;

  /** The offset of the hours: the offset of the first request with a time. */
  private @Nullable ZoneOffset offset;

  /** The counts by hour, from the epoch, in the offset. */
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
    this.filter = filter;
    this.maxRows = maxRows;
    this.maxRowChars = maxRowChars;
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
    @Nullable RequestLine request = cut ? null : RequestLine.parse(line);
    if (request == null) {
      if (this.unrecognized.size() < MAX_UNRECOGNIZED) this.unrecognized.add(new Unrecognized(n, cut(line, UNRECOGNIZED_LENGTH)));
      return;
    }
    this.recognized++;
    if (!this.filter.matches(request)) return;
    this.matched++;
    this.statuses[request.status]++;
    @Nullable IpAddress ip = IpAddress.parse(request.address);
    if (ip != null) this.ranges.add(ip.range());
    else this.notIp++;
    this.addresses.add(cut(request.address, FIELD_LENGTH));
    if (request.agent != null) this.agents.add(cut(request.agent, AGENT_LENGTH));
    @Nullable OffsetDateTime time = request.time;
    if (time != null) {
      if (this.offset == null) this.offset = time.getOffset();
      Instant instant = time.toInstant();
      if (this.first == null || instant.isBefore(this.first.toInstant())) this.first = time;
      if (this.last == null || !instant.isBefore(this.last.toInstant())) this.last = time;
      long hour = Math.floorDiv(instant.getEpochSecond() + this.offset.getTotalSeconds(), 3600);
      long[] count = this.hours.get(hour);
      if (count != null) count[0]++;
      else if (this.hours.size() < MAX_VALUES) this.hours.put(hour, new long[]{1});
      else this.hoursDropped++;
    }
    keep(new Row(n, request));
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

  long notIp() {
    return this.notIp;
  }

  @Nullable OffsetDateTime first() {
    return this.first;
  }

  @Nullable OffsetDateTime last() {
    return this.last;
  }

  @Nullable ZoneOffset offset() {
    return this.offset;
  }

  /**
   * @return the counts of the last {@link #MAX_HOURS} hours, up to the hour of the last request, every
   *   hour included (as {@code [hour from the epoch in the offset, count]}), oldest first.
   */
  List<long[]> hours() {
    List<long[]> hours = new ArrayList<>();
    if (this.hours.isEmpty()) return hours;
    long last = this.hours.lastKey();
    long first = Math.max(this.hours.firstKey(), last - MAX_HOURS + 1);
    for (long hour = first; hour <= last; hour++) {
      long[] count = this.hours.get(hour);
      hours.add(new long[]{hour, count != null ? count[0] : 0});
    }
    return hours;
  }

  /**
   * @return the requests with a time in an hour before those of {@link #hours()}, or not counted
   *   because too many hours are tracked.
   */
  long hoursEarlier() {
    if (this.hours.isEmpty()) return this.hoursDropped;
    long first = this.hours.lastKey() - MAX_HOURS + 1;
    long earlier = this.hoursDropped;
    for (long[] count : this.hours.headMap(first).values()) earlier += count[0];
    return earlier;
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

    private final Map<String, long[]> counts = new HashMap<>();

    private long total = 0;

    /** The requests whose value was not tracked. */
    private long untracked = 0;

    void add(String value) {
      this.total++;
      long[] count = this.counts.get(value);
      if (count != null) count[0]++;
      else if (this.counts.size() < MAX_VALUES) this.counts.put(value, new long[]{1});
      else this.untracked++;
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
      List<Map.Entry<String, Long>> all = new ArrayList<>(this.counts.size());
      for (Map.Entry<String, long[]> e : this.counts.entrySet()) all.add(Map.entry(e.getKey(), e.getValue()[0]));
      all.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : Long.compare(b.getValue(), a.getValue()));
      return all.subList(0, Math.min(count, all.size()));
    }

    /**
     * @return the number of distinct values tracked.
     */
    int distinct() {
      return this.counts.size();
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
      long chars = 64 + this.address.length() + this.user.length() + this.target.length();
      if (this.method != null) chars += this.method.length();
      if (this.protocol != null) chars += this.protocol.length();
      if (this.referer != null) chars += this.referer.length();
      if (this.agent != null) chars += this.agent.length();
      this.chars = chars;
    }

    private String cut(String field, String value, int length) {
      if (value.length() > length) this.cut.add(field);
      return RequestStats.cut(value, length);
    }
  }

}
