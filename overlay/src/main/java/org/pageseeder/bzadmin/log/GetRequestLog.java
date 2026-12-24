package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.NoSuchFileException;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.OutputWriter.ContextOption;
import org.pageseeder.berlioz.output.OutputWriter.FieldOption;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;
import org.pageseeder.bzadmin.access.ClientForwarding;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;
import org.pageseeder.bzadmin.log.RequestStats.Counts;
import org.pageseeder.bzadmin.log.RequestStats.Row;
import org.pageseeder.bzadmin.log.RequestStats.Unrecognized;

import org.jspecify.annotations.Nullable;

/**
 * Analyses a log file listed by {@link ListLogFiles} as a request log, in the extended NCSA format
 * that Jetty writes by default or the NCSA format (see {@link RequestLine}): the counts of the
 * requests by status, address range, address, User Agent, group of User Agent, path, directory, method,
 * referrer, host of the referrer and hour, and the most recent requests, all of the requests that match the filters.
 *
 * <p>The work is bounded: the last bytes of a text file, or an archive from its start, up to
 * {@value AnalysisLimit#DEFAULT_MIB} MiB unless the global property {@value AnalysisLimit#PROPERTY}
 * says otherwise, {@value AnalysisLimit#MAX_MIB} MiB at most (for an archive, of text and of compressed
 * data); lines of at most
 * {@value GetLogEntries#MAX_LINE_LENGTH} characters; {@value RequestStats#MAX_VALUES} values per
 * grouping; at most {@value #MAX_ROWS} rows of at most {@value #MAX_ROW_CHARS} characters together;
 * and at most {@value LogReads#MAX_ANALYSES} analyses at the same time. Nothing is kept
 * after the response.
 *
 * <p>Times are written in the time zone of the server, the one in which log files are usually
 * rotated and named, whatever the offset logged (the instants are the same). The hours are those of
 * one day in that zone: the date in the name of the file ({@code 2026_12_09.request.log}) when the
 * file has requests on that day, otherwise the day of the last request.
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li>{@code id} or {@code name}: the log file, as for {@link GetLogEntries}; without either,
 *     {@code <no-log reason="no-file"/>} with a 200, and nothing is read</li>
 *   <li>{@code status}: status codes or classes, comma-separated ({@code 404}, {@code 4xx,500})</li>
 *   <li>{@code ip}: a client address, or a range in CIDR notation</li>
 *   <li>{@code agent}: text in the User Agent, ignoring case</li>
 *   <li>{@code agent-group}: the group of the User Agent, ignoring case ({@code Chrome 120 on macOS},
 *     {@code Googlebot}, {@code curl}; see {@link AgentGroup})</li>
 *   <li>{@code path}: the path of the target, without its query; with a {@code *} at its end,
 *   its start or both, the start, the end or a part of it: {@code /wp-admin/*}, {@code *.php}</li>
 *   <li>{@code method}: methods, comma-separated ({@code POST}, {@code GET,HEAD}); {@code -} for none</li>
 *   <li>{@code hour}: the hour of the requests in the zone of the server, from 0 to 23</li>
 *   <li>{@code referer}: the referrer as logged, with {@code *} as for the path; {@code -} for none</li>
 *   <li>{@code referer-host}: the host of the referrer, ignoring case ({@code www.google.com}); {@code -} for none</li>
 *   <li>{@code rows}: the number of requests to return, {@value #DEFAULT_ROWS} by default, at most {@value #MAX_ROWS}</li>
 * </ul>
 *
 * <pre>{@code
 * <request-log id="..." name="2026_12_09.request.log" size="73400320" read="73400320" limit="134217728"
 *              limit-max="1073741824" lines="268114" recognized="268110" unrecognized="4" matched="1250" first="..." last="...">
 *   <filter status="4xx"/>
 *   <formats><format name="extended-ncsa" count="268107"/><format name="ncsa" count="3"/></formats>
 *   <unrecognized-line n="1">...</unrecognized-line>
 *   <statuses><status code="404" class="4xx" count="1203"/></statuses>
 *   <ranges overflow="false" not-ip="0"><range cidr="203.0.113.0/24" count="1250"/><range cidr="10.0.0.0/24" count="9" scope="private"/></ranges>
 *   <addresses overflow="false" proxy="127.0.0.1"><address ip="203.0.113.7" count="1100" self="true"/><other count="150" values="31"/></addresses>
 *   <agents overflow="false"><agent count="900">Mozilla/5.0 ...</agent><other count="350" values="12"/></agents>
 *   <agent-groups overflow="false"><agent-group count="900" kind="browser" name="Chrome 120 on macOS"/></agent-groups>
 *   <referers overflow="false"><referer count="700">-</referer><referer count="550">https://www.google.com/</referer></referers>
 *   <referer-hosts overflow="false" empty="0" not-url="0"><referer-host count="700" host="-"/><referer-host count="550" host="www.google.com"/></referer-hosts>
 *   <hours zone="Australia/Sydney" day="2026-12-09" offset="+11:00" outside="0">
 *     <hour start="2026-12-09T00:00:00+11:00" count="41" count-2xx="38" count-3xx="1" count-4xx="2" count-5xx="0"/></hours>
 *   <rows requested="1000" kept="1000" dropped="0"><row n="268100" ip="..." scope="private" user="-" time="..." method="GET" target="/missing.html"
 *         protocol="HTTP/1.1" status="404" bytes="312" referer="-" agent="..."/></rows>
 * </request-log>
 * }</pre>
 *
 * <p>{@code formats} has the recognized lines in each format found, whatever the filters, the most common
 * format first.
 *
 * <p>Without an {@code ip} filter, {@code proxy} on {@code addresses} is the address of more than half of
 * the requests when it is loopback, private or link-local: the address of a proxy, when the container
 * does not apply the forwarded headers before it logs the request.
 *
 * <p>{@code scope} on an address, a range or a row is the scope of the address when it is not public:
 * {@code loopback}, {@code private}, {@code link-local} or {@code shared} (see {@link IpAddress.Scope}).
 *
 * <p>{@code self} marks the address of the administrator making this request, only when the file has
 * requests of today in the zone of the server (an address seen days ago may have been someone else's),
 * and not when the container reports a proxy's address instead of the client's.
 *
 * <p>Errors: {@code <no-log id="..."/>} with a 404 for an unknown file, {@code <no-log reason="busy"/>}
 * with a 503 when too many log files are read, {@code <no-log reason="invalid-filter" parameter="ip"/>}
 * with a 400 for an invalid filter.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 */
public final class GetRequestLog implements Generator {

  static final int DEFAULT_ROWS = 1000;

  static final int MAX_ROWS = 10_000;

  /** The most characters of the rows together. */
  static final long MAX_ROW_CHARS = 4L * 1024 * 1024;

  /*
   * The most values written of each grouping, by count: the page shows the first 10 and the others
   * on demand, without reading the file again.
   */

  static final int TOP_RANGES = 50;

  static final int TOP_ADDRESSES = 100;

  static final int TOP_AGENTS = 100;

  static final int TOP_AGENT_GROUPS = 100;

  static final int TOP_PATHS = 100;

  static final int TOP_DIRECTORIES = 50;

  static final int TOP_METHODS = 100;

  static final int TOP_REFERERS = 100;

  static final int TOP_REFERER_HOSTS = 100;

  private static final String STATUS = "status";

  private static final String METHOD = "method";

  private static final String REFERER = "referer";

  private static final String AGENT = "agent";

  private static final String COUNT = "count";

  private static final String VALUES = "values";

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    String id = req.getParameter("id");
    String name = id == null ? req.getParameter("name") : null;
    // No file selected: the page shows the selector only (an analysis starts only when asked)
    if (id == null && name == null) return noLog(null, null, "no-file", ContentStatus.OK, out);
    // The zone of the hours, and of the hour filter
    ZoneId zone = ZoneId.systemDefault();
    RequestFilter filter;
    try {
      filter = filter(req, zone);
    } catch (RequestFilter.Invalid ex) {
      return invalidFilter(id, name, ex, out);
    }
    int rows = req.parameter("rows").asInt().clamp(1, MAX_ROWS).defaultValue(DEFAULT_ROWS);
    LogFiles logs = LogFiles.fromSettings();
    LogFile file = id != null ? logs.find(id) : logs.findByName(name);
    if (file == null) return noLog(id, name, null, ContentStatus.NOT_FOUND, out);
    long limit = AnalysisLimit.bytes();
    if (!LogReads.acquireAnalysis()) return noLog(id, name, "busy", ContentStatus.SERVICE_UNAVAILABLE, out);
    RequestStats stats = new RequestStats(filter, rows, MAX_ROW_CHARS, zone, dateInName(file.name()));
    RequestScan scan;
    try (SeekableByteChannel channel = file.open()) {
      scan = file.compressed()
          ? RequestScan.compressed(channel, stats, GetLogEntries.MAX_LINE_LENGTH, limit, limit)
          : RequestScan.text(channel, stats, limit, GetLogEntries.MAX_LINE_LENGTH);
    } catch (NoSuchFileException ex) {
      // Deleted or replaced by a link since it was listed
      return noLog(id, name, null, ContentStatus.NOT_FOUND, out);
    } catch (IOException ex) {
      throw new UncheckedIOException(ex);
    } finally {
      LogReads.releaseAnalysis();
    }
    ClientForwarding forwarding = AdminGuard.forwarding(req);
    IpAddress self = forwarding != null ? self(forwarding.address(), forwarding.applied(), stats) : null;
    write(file, scan, limit, filter, stats, self, out);
    return Response.ok();
  }

  private static RequestFilter filter(Request req, ZoneId zone) {
    return RequestFilter.builder()
        .status(req.getParameter(STATUS))
        .ip(req.getParameter("ip"))
        .agent(req.getParameter(AGENT))
        .agentGroup(req.getParameter("agent-group"))
        .path(req.getParameter("path"))
        .method(req.getParameter(METHOD))
        .hour(req.getParameter("hour"))
        .zone(zone)
        .referer(req.getParameter(REFERER))
        .refererHost(req.getParameter("referer-host"))
        .build();
  }

  private static Response invalidFilter(@Nullable String id, @Nullable String name, RequestFilter.Invalid ex,
      OutputWriter out) {
    out.startObject("no-log");
    if (id != null) out.field("id", id);
    if (name != null) out.field("name", name);
    out.field("reason", "invalid-filter");
    out.field("parameter", ex.parameter());
    out.endObject();
    return Response.status(ContentStatus.BAD_REQUEST);
  }

  private static void write(LogFile file, RequestScan scan, long limit, RequestFilter filter, RequestStats stats,
      @Nullable IpAddress self, OutputWriter out) {
    out.startObject("request-log");
    scanFields(file, scan, limit, out);
    out.field("lines", stats.lines());
    out.field("recognized", stats.recognized());
    out.field("unrecognized", stats.lines() - stats.recognized());
    out.field("matched", stats.matched());
    // Every time in the zone of the hours, the server's, so that the page reads one clock
    ZoneId zone = stats.zone();
    OffsetDateTime first = stats.first();
    OffsetDateTime last = stats.last();
    if (first != null) out.field("first", time(first, zone));
    if (last != null) out.field("last", time(last, zone));

    out.startObject("filter");
    for (String[] parameter : filter.parameters()) out.field(parameter[0], parameter[1]);
    out.endObject();

    formats(stats, out);
    unrecognized(stats, out);
    statuses(stats, out);

    out.startObject("ranges");
    out.field("not-ip", stats.notIp());
    counts(stats.ranges, TOP_RANGES, "range", "cidr", false, (cidr, o) -> scope(IpAddress.rangeScope(cidr), o), out);
    out.endObject();

    out.startObject("addresses");
    String proxy = filter.ip() == null ? proxy(stats.addresses) : null;
    if (proxy != null) out.field("proxy", proxy);
    IpAddress me = self != null && (proxy == null || !self.equals(IpAddress.parse(proxy))) ? self : null;
    counts(stats.addresses, TOP_ADDRESSES, "address", "ip", false, (address, o) -> {
      IpAddress ip = IpAddress.parse(address);
      if (ip == null) return;
      scope(ip.scope(), o);
      if (ip.equals(me)) o.field("self", true);
    }, out);
    out.endObject();

    out.startObject("agents");
    counts(stats.agents, TOP_AGENTS, AGENT, "text", true, out);
    out.endObject();

    out.startObject("agent-groups");
    counts(stats.agentGroups, TOP_AGENT_GROUPS, "agent-group", "name", false, (group, o) -> o.field("kind", stats.agentKind(group).id()), out);
    out.endObject();

    out.startObject("paths");
    counts(stats.paths, TOP_PATHS, "path", "text", true, out);
    out.endObject();

    out.startObject("directories");
    out.field("not-path", stats.notPath());
    counts(stats.directories, TOP_DIRECTORIES, "directory", "text", true, out);
    out.endObject();

    out.startObject("methods");
    counts(stats.methods, TOP_METHODS, METHOD, "text", true, out);
    out.endObject();

    out.startObject("referers");
    counts(stats.referers, TOP_REFERERS, REFERER, "text", true, out);
    out.endObject();

    out.startObject("referer-hosts");
    out.field("empty", stats.emptyReferer());
    out.field("not-url", stats.notUrl());
    counts(stats.refererHosts, TOP_REFERER_HOSTS, "referer-host", "host", false, out);
    out.endObject();

    hours(stats, zone, out);
    rows(stats, zone, out);

    out.endObject();
  }

  /** The size of the file, how much of it was read and how much could be. */
  private static void scanFields(LogFile file, RequestScan scan, long limit, OutputWriter out) {
    out.field("id", file.id());
    out.field("name", file.name());
    out.field("size", scan.size);
    if (file.compressed()) {
      out.field("compressed", true);
      if (scan.stopped != null) out.field("stopped", scan.stopped.toString());
      if (scan.uncompressedSize >= 0) out.field("uncompressed-size", scan.uncompressedSize);
      if (scan.reportedSize >= 0) out.field("reported-size", scan.reportedSize);
    }
    out.field("read", scan.read);
    out.field("partial", scan.partial());
    if (scan.partial()) out.field("from", scan.from);
    out.field("limit", limit);
    out.field("limit-max", AnalysisLimit.MAX_BYTES);
  }

  private static void formats(RequestStats stats, OutputWriter out) {
    out.startObject("formats");
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    for (Map.Entry<RequestLine.Format, Long> e : stats.formats()) {
      out.startObject("format");
      out.field("name", e.getKey().id);
      out.field(COUNT, e.getValue());
      out.endObject();
    }
    out.endArray();
    out.endObject();
  }

  private static void unrecognized(RequestStats stats, OutputWriter out) {
    out.startArray("unrecognized-lines", ContextOption.JSON_ONLY);
    for (Unrecognized line : stats.unrecognized()) {
      out.startObject("unrecognized-line");
      if (line.n > 0) out.field("n", line.n);
      out.field("text", line.text, FieldOption.XML_TEXT);
      out.endObject();
    }
    out.endArray();
  }

  private static void statuses(RequestStats stats, OutputWriter out) {
    out.startObject("statuses");
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    long[] statuses = stats.statuses();
    for (int code = 0; code < statuses.length; code++) {
      if (statuses[code] == 0) continue;
      out.startObject(STATUS);
      out.field("code", code);
      out.field("class", code / 100 + "xx");
      out.field(COUNT, statuses[code]);
      out.endObject();
    }
    out.endArray();
    out.endObject();
  }

  private static void hours(RequestStats stats, ZoneId zone, OutputWriter out) {
    LocalDate day = stats.hoursDay();
    out.startObject("hours");
    out.field("zone", zone.getId());
    if (day != null) {
      out.field("day", day.toString());
      out.field("offset", offset(zone, day.atStartOfDay()).getId());
    }
    out.field("outside", stats.hoursOutside());
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    for (long[] hour : stats.hours()) {
      LocalDateTime start = RequestStats.localTime(hour[0]);
      out.startObject("hour");
      out.field("start", time(OffsetDateTime.of(start, offset(zone, start))));
      out.field(COUNT, hour[1]);
      for (int type = 2; type <= 5; type++) out.field("count-" + type + "xx", hour[type]);
      out.endObject();
    }
    out.endArray();
    out.endObject();
  }

  private static void rows(RequestStats stats, ZoneId zone, OutputWriter out) {
    List<Row> rows = stats.rows();
    out.startObject("rows");
    out.field("requested", stats.maxRows());
    out.field("kept", rows.size());
    out.field("dropped", stats.rowsDropped());
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    for (Row row : rows) row(row, zone, out);
    out.endArray();
    out.endObject();
  }

  /** Writes the scope of an address or range, unless public or unknown. */
  private static void scope(IpAddress.@Nullable Scope scope, OutputWriter out) {
    if (scope != null && scope != IpAddress.Scope.PUBLIC) out.field("scope", scope.id);
  }

  /**
   * The address of the administrator, to mark among the clients: only when the file has requests of
   * today, and not when the container did not apply the forwarded headers (the address is then the
   * proxy's, as is everyone's).
   *
   * @param address The address of the administrator, as the container reports it.
   * @param applied Whether the container applied the forwarded headers ({@link ClientForwarding#applied()}).
   * @param stats   The analysis of the file.
   * @return the address of the administrator, or {@code null}.
   */
  static @Nullable IpAddress self(String address, @Nullable Boolean applied, RequestStats stats) {
    if (Boolean.FALSE.equals(applied)) return null;
    OffsetDateTime last = stats.last();
    ZoneId zone = stats.zone();
    if (last == null || !last.atZoneSameInstant(zone).toLocalDate().equals(LocalDate.now(zone))) return null;
    return IpAddress.parse(address);
  }

  /**
   * @return the address of more than half of the requests when it is internal, as a proxy's is when the
   *   container does not apply the forwarded headers before logging; otherwise {@code null}.
   */
  static @Nullable String proxy(Counts addresses) {
    List<Map.Entry<String, Long>> top = addresses.top(1);
    if (top.isEmpty() || top.get(0).getValue() * 2 <= addresses.total()) return null;
    String address = top.get(0).getKey();
    IpAddress ip = IpAddress.parse(address);
    return ip != null && ip.isInternal() ? address : null;
  }

  /**
   * The values with the largest counts, then the others together.
   *
   * @param text Whether the value is the text of the element in XML.
   */
  private static void counts(Counts counts, int top, String element, String field, boolean text, OutputWriter out) {
    counts(counts, top, element, field, text, null, out);
  }

  /**
   * The values with the largest counts, then the others together.
   *
   * @param text   Whether the value is the text of the element in XML.
   * @param fields Writes the fields that describe each value, before it, or {@code null} for none.
   */
  private static void counts(Counts counts, int top, String element, String field, boolean text,
      @Nullable BiConsumer<String, OutputWriter> fields, OutputWriter out) {
    out.field("overflow", counts.overflow());
    List<Map.Entry<String, Long>> leading = counts.top(top);
    long shown = 0;
    out.startArray(VALUES, ContextOption.JSON_ONLY);
    for (Map.Entry<String, Long> e : leading) {
      out.startObject(element);
      out.field(COUNT, e.getValue());
      if (fields != null) fields.accept(e.getKey(), out);
      out.field(field, e.getKey(), text ? FieldOption.XML_TEXT : FieldOption.DEFAULT);
      out.endObject();
      shown += e.getValue();
    }
    out.endArray();
    if (counts.total() > shown) {
      out.startObject("other");
      out.field(COUNT, counts.total() - shown);
      // Not known when values were not tracked
      if (!counts.overflow()) out.field(VALUES,counts.distinct() - leading.size());
      out.endObject();
    }
  }

  private static void row(Row row, ZoneId zone, OutputWriter out) {
    out.startObject("row");
    if (row.n > 0) out.field("n", row.n);
    out.field("ip", row.address);
    IpAddress ip = IpAddress.parse(row.address);
    if (ip != null) scope(ip.scope(), out);
    out.field("user", row.user);
    if (row.time != null) out.field("time", time(row.time, zone));
    if (row.method != null) out.field(METHOD, row.method);
    out.field("target", row.target);
    if (row.protocol != null) out.field("protocol", row.protocol);
    out.field(STATUS, row.status);
    if (row.bytes >= 0) out.field("bytes", row.bytes);
    if (row.referer != null) out.field(REFERER, row.referer);
    if (row.agent != null) out.field(AGENT, row.agent);
    if (!row.cut.isEmpty()) out.field("cut", String.join(" ", row.cut));
    out.endObject();
  }

  /** The date (year, month and day) in the name of a file, such as {@code 2026_12_09.request.log}. */
  static final Pattern DATE_IN_NAME = Pattern.compile("(?<!\\d)((?:19|20)\\d{2})[-_](0[1-9]|1[0-2])[-_](0[1-9]|[12]\\d|3[01])(?!\\d)");

  /** @return the first valid date in the name of the file, if any. */
  static @Nullable LocalDate dateInName(String name) {
    Matcher m = DATE_IN_NAME.matcher(name);
    while (m.find()) {
      try {
        return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)));
      } catch (DateTimeException ex) {
        // Such as February 31st: not a date
      }
    }
    return null;
  }

  /** @return the offset of a local time in the zone; for a time skipped by a change, the offset before it. */
  private static ZoneOffset offset(ZoneId zone, LocalDateTime time) {
    return zone.getRules().getOffset(time);
  }

  /** @return the same instant as a time in the zone. */
  static String time(OffsetDateTime time, ZoneId zone) {
    return time(time.atZoneSameInstant(zone).toOffsetDateTime());
  }

  private static String time(OffsetDateTime time) {
    return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(time);
  }

  private static Response noLog(@Nullable String id, @Nullable String name, @Nullable String reason, ContentStatus status, OutputWriter out) {
    out.startObject("no-log");
    if (id != null) out.field("id", id);
    if (name != null) out.field("name", name);
    if (reason != null) out.field("reason", reason);
    out.endObject();
    return Response.status(status);
  }

}
