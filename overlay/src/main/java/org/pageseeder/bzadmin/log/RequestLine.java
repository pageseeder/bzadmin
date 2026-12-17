package org.pageseeder.bzadmin.log;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.jspecify.annotations.Nullable;

/**
 * A line of a request log, in the extended NCSA format that Jetty writes by default, or the NCSA
 * format without the referrer and User Agent:
 *
 * <pre>
 * 203.0.113.7 - - [10/Dec/2026:07:56:24 +0000] "GET /home.html HTTP/1.1" 200 5123 "https://example.org/" "Mozilla/5.0 …"
 * 203.0.113.7 - alice [10/Dec/2026:07:56:24 +0000] "GET /home.html HTTP/1.1" 200 5123
 * </pre>
 *
 * <p>These are Jetty's {@code CustomRequestLog.EXTENDED_NCSA_FORMAT} and {@code NCSA_FORMAT}, and
 * the {@code combined} and {@code common} formats of Tomcat and Apache. Fields after the last field
 * of a format are ignored, such as the latency that Jetty 9 can add. Quoted fields may hold
 * {@code \"} and {@code \\}; a quote ends a field only before a space or the end of the line, so an
 * unescaped quote inside a field does not end it early.
 */
final class RequestLine {

  /** The formats recognized. */
  enum Format {

    /** With the referrer and User Agent. */
    EXTENDED_NCSA("extended-ncsa"),

    /** Without the referrer and User Agent. */
    NCSA("ncsa");

    /** The name of the format in the output. */
    final String id;

    Format(String id) {
      this.id = id;
    }
  }

  private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

  final String address;

  final String user;

  /** The time, or {@code null} if it does not parse. */
  final @Nullable OffsetDateTime time;

  /** The method, or {@code null} when the request line is not a method, a target and a protocol. */
  final @Nullable String method;

  /** The target of the request, or the whole request line when it cannot be split. */
  final String target;

  final @Nullable String protocol;

  final int status;

  /** The bytes sent, or -1 for {@code -}. */
  final long bytes;

  /** The referrer, {@code -} for none, or {@code null} in the NCSA format. */
  final @Nullable String referer;

  /** The User Agent, {@code -} for none, or {@code null} in the NCSA format. */
  final @Nullable String agent;

  private RequestLine(String address, String user, @Nullable OffsetDateTime time, String request, int status, long bytes,
      @Nullable Extended extended) {
    this.address = address;
    this.user = user;
    this.time = time;
    this.status = status;
    this.bytes = bytes;
    this.referer = extended != null ? extended.referer : null;
    this.agent = extended != null ? extended.agent : null;
    int first = request.indexOf(' ');
    int last = request.lastIndexOf(' ');
    if (first > 0 && last > first + 1 && isMethod(request, first) && request.startsWith("HTTP/", last + 1)) {
      this.method = request.substring(0, first);
      this.target = request.substring(first + 1, last);
      this.protocol = request.substring(last + 1);
    } else {
      this.method = null;
      this.target = request;
      this.protocol = null;
    }
  }

  /**
   * @return the format of the line: the extended format when it has the referrer and User Agent.
   */
  Format format() {
    return this.agent != null ? Format.EXTENDED_NCSA : Format.NCSA;
  }

  /**
   * @param line A line of a request log, without its line feed.
   * @return the request, or {@code null} if the line is in neither format.
   */
  static @Nullable RequestLine parse(String line) {
    Reader r = new Reader(line);
    String address = r.token();
    // The ident is ignored
    if (address == null || r.nextToken() == null) return null;
    String user = r.nextToken();
    if (user == null) return null;
    String time = r.nextBracketed();
    if (time == null) return null;
    String request = r.nextQuoted();
    if (request == null) return null;
    int status = r.nextStatus();
    if (status < 0) return null;
    long bytes = bytes(r.nextToken());
    if (bytes < -1) return null;
    // Extended when both quoted fields follow; anything else after the NCSA fields is ignored
    Extended extended = Extended.read(r);
    return new RequestLine(address, user, parseTime(time), request, status, bytes, extended);
  }

  /**
   * @return the bytes, -1 for {@code -}, or -2 if missing or not a number.
   */
  private static long bytes(@Nullable String size) {
    if (size == null) return -2;
    if ("-".equals(size)) return -1;
    if (size.length() > 18) return -2;
    long bytes = 0;
    for (int i = 0; i < size.length(); i++) {
      char c = size.charAt(i);
      if (c < '0' || c > '9') return -2;
      bytes = bytes * 10 + (c - '0');
    }
    return bytes;
  }

  /**
   * @param time The time as NCSA logs write it: {@code 10/Dec/2026:07:56:24 +0000}.
   * @return the time, or {@code null} if it is not in that form.
   */
  static @Nullable OffsetDateTime parseTime(String time) {
    if (time.length() != 26 || time.charAt(2) != '/' || time.charAt(6) != '/' || time.charAt(11) != ':' || time.charAt(14) != ':'
        || time.charAt(17) != ':' || time.charAt(20) != ' ') return null;
    int month = -1;
    for (int i = 0; i < MONTHS.length; i++) {
      if (time.regionMatches(3, MONTHS[i], 0, 3)) month = i + 1;
    }
    int day = digits(time, 0, 2);
    int year = digits(time, 7, 4);
    int hour = digits(time, 12, 2);
    int minute = digits(time, 15, 2);
    int second = digits(time, 18, 2);
    int offsetHours = digits(time, 22, 2);
    int offsetMinutes = digits(time, 24, 2);
    char sign = time.charAt(21);
    if (month < 0 || day < 0 || year < 0 || hour < 0 || minute < 0 || second < 0 || offsetHours < 0 || offsetMinutes < 0
        || (sign != '+' && sign != '-')) return null;
    try {
      int offset = (offsetHours * 3600 + offsetMinutes * 60) * (sign == '-' ? -1 : 1);
      return OffsetDateTime.of(year, month, day, hour, minute, second, 0, ZoneOffset.ofTotalSeconds(offset));
    } catch (DateTimeException ex) {
      return null;
    }
  }

  private static int digits(String s, int start, int count) {
    int value = 0;
    for (int i = start; i < start + count; i++) {
      char c = s.charAt(i);
      if (c < '0' || c > '9') return -1;
      value = value * 10 + (c - '0');
    }
    return value;
  }

  /**
   * @return whether the start of the request line, up to the first space, can be a method: letters only.
   */
  private static boolean isMethod(String request, int end) {
    for (int i = 0; i < end; i++) {
      char c = request.charAt(i);
      if ((c < 'A' || c > 'Z') && (c < 'a' || c > 'z')) return false;
    }
    return true;
  }

  /**
   * The referrer and User Agent of the extended format.
   */
  private static final class Extended {

    private final String referer;

    private final String agent;

    private Extended(String referer, String agent) {
      this.referer = referer;
      this.agent = agent;
    }

    /** @return both quoted fields, each after a space, or {@code null} if they do not follow. */
    static @Nullable Extended read(Reader r) {
      String referer = r.nextQuoted();
      String agent = referer != null ? r.nextQuoted() : null;
      return referer != null && agent != null && r.endOfField() ? new Extended(referer, agent) : null;
    }
  }

  /**
   * Reads the fields of a line from left to right.
   */
  private static final class Reader {

    private final String line;

    private int position = 0;

    Reader(String line) {
      this.line = line;
    }

    /** @return whether a space was read. */
    boolean space() {
      if (this.position < this.line.length() && this.line.charAt(this.position) == ' ') {
        this.position++;
        return true;
      }
      return false;
    }

    /** @return whether the position is at the end of a field: a space or the end of the line. */
    boolean endOfField() {
      return this.position == this.line.length() || this.line.charAt(this.position) == ' ';
    }

    /** @return the characters up to the next space or the end of the line, or {@code null} if there are none. */
    @Nullable String token() {
      int start = this.position;
      while (this.position < this.line.length() && this.line.charAt(this.position) != ' ') this.position++;
      return this.position > start ? this.line.substring(start, this.position) : null;
    }

    /** @return the token after a space, or {@code null}. */
    @Nullable String nextToken() {
      return space() ? token() : null;
    }

    /** @return the characters between square brackets after a space, or {@code null}. */
    @Nullable String nextBracketed() {
      return space() ? bracketed() : null;
    }

    /** @return the quoted field after a space, or {@code null}. */
    @Nullable String nextQuoted() {
      return space() ? quoted() : null;
    }

    /** @return the status after a space, or -1. */
    int nextStatus() {
      return space() ? status() : -1;
    }

    /** @return the characters between square brackets, or {@code null}. */
    @Nullable String bracketed() {
      if (this.position >= this.line.length() || this.line.charAt(this.position) != '[') return null;
      int end = this.line.indexOf(']', this.position);
      if (end < 0) return null;
      String value = this.line.substring(this.position + 1, end);
      this.position = end + 1;
      return value;
    }

    /** @return the three digits of a status, or -1. */
    int status() {
      if (this.position + 3 > this.line.length()) return -1;
      int status = digits(this.line, this.position, 3);
      if (status < 0) return -1;
      this.position += 3;
      return endOfField() ? status : -1;
    }

    /** @return the unescaped characters between quotes, or {@code null}. */
    @Nullable String quoted() {
      int length = this.line.length();
      if (this.position >= length || this.line.charAt(this.position) != '"') return null;
      StringBuilder value = new StringBuilder();
      int i = this.position + 1;
      while (i < length) {
        char c = this.line.charAt(i);
        if (c == '\\' && i + 1 < length && (this.line.charAt(i + 1) == '"' || this.line.charAt(i + 1) == '\\')) {
          value.append(this.line.charAt(i + 1));
          i += 2;
        } else if (c == '"' && (i + 1 == length || this.line.charAt(i + 1) == ' ')) {
          this.position = i + 1;
          return value.toString();
        } else {
          value.append(c);
          i++;
        }
      }
      return null;
    }
  }

}
