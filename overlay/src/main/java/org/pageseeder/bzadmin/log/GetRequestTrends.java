package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.NoSuchFileException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeSet;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

import org.jspecify.annotations.Nullable;

/**
 * The last 14 days of a daily request log ({@link RequestSeries}), and the summaries of the days
 * selected, as {@link GetRequestTrend} writes them, for the Trends view of the Logs page.
 *
 * <p><b>Beta.</b> The output may change in a later version. Like the other generators of the admin
 * pages, it is designed for those pages.
 *
 * <p>The work is bounded by that of {@link GetRequestTrend} for each day selected, at most
 * {@value #PERIOD}: a summary in memory is used while its file is unchanged, or for a minute while
 * it grows, so selecting one more day reads only its file.
 *
 * <h3>Parameters</h3>
 * <ul>
 *   <li>{@code log}: the key of a series, such as {@code logs/*.request.log}; by default, or when
 *     unknown, the series with the most recent file</li>
 *   <li>{@code day}: a date selected, such as {@code 2026-12-23}, repeated for each day selected; those
 *     of the 14 days to the most recent file that have a file are kept, and by default the most recent day is selected</li>
 * </ul>
 *
 * <pre>{@code
 * <request-trends log="logs/*.request.log" start="2026-12-10" end="2026-12-23">
 *   <series key="logs/*.request.log" selected="true"/>
 *   <day date="2026-12-10" id="0123456789abcdef" name="2026_12_10.request.log" size="1234"/>
 *   <day date="2026-12-11"/>
 *   <day date="2026-12-23" id="..." name="2026_12_23.request.log" size="1234" selected="true"/>
 *   <request-trend id="..." name="2026_12_23.request.log" ...>...</request-trend>
 * </request-trends>
 * }</pre>
 *
 * <p>A day without a file has no {@code id}. {@code compressed="true"} marks a gzip archive, whose
 * {@code size} is its size on disk. The summaries are those of the days selected, in order
 * of date. Without a daily request log, {@code <request-trends/>} has no series. When too many log
 * files are being read, {@code <no-log reason="busy"/>} follows the days, with a 503.
 *
 * @author Christophe Lauret
 * @version 0.14.3
 * @since 0.14.3
 */
@Beta
public final class GetRequestTrends implements Generator {

  /** The days to choose from, to the most recent file, and so the most selected. */
  static final int PERIOD = 14;

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    List<RequestSeries> all = RequestSeries.of(LogFiles.fromSettings().list());
    RequestSeries series = RequestSeries.find(all, req.getParameter("log"));
    out.startObject("request-trends");
    if (series == null) {
      out.endObject();
      return Response.ok();
    }
    LocalDate end = series.last();
    LocalDate start = end.minusDays(PERIOD - 1L);
    NavigableMap<LocalDate, LogFile> days = series.days().subMap(start, true, end, true);
    TreeSet<LocalDate> selected = selected(req.parameterValues("day"), days);
    if (selected.isEmpty()) selected.add(end);

    out.field("log", series.key());
    out.field("start", start.toString());
    out.field("end", end.toString());
    writeSeries(all, series, out);
    writeDays(start, end, days, selected, out);

    // Read every summary before writing any, so that a busy server writes none
    List<RequestTrend> trends = load(selected, days);
    if (trends == null) {
      out.startObject("no-log");
      out.field("reason", "busy");
      out.endObject();
      out.endObject();
      return Response.status(ContentStatus.SERVICE_UNAVAILABLE);
    }
    for (RequestTrend trend : trends) GetRequestTrend.write(trend, out);
    out.endObject();
    return Response.ok();
  }

  private static void writeSeries(List<RequestSeries> all, RequestSeries series, OutputWriter out) {
    for (RequestSeries s : all) {
      out.startObject("series");
      out.field("key", s.key());
      if (s == series) out.field("selected", true);
      out.endObject();
    }
  }

  private static void writeDays(LocalDate start, LocalDate end, Map<LocalDate, LogFile> days,
      Set<LocalDate> selected, OutputWriter out) {
    for (LocalDate date = start; !date.isAfter(end); date = date.plusDays(1)) {
      out.startObject("day");
      out.field("date", date.toString());
      LogFile file = days.get(date);
      if (file != null) {
        out.field("id", file.id());
        out.field("name", file.name());
        out.field("size", file.size());
        if (file.compressed()) out.field("compressed", true);
        if (selected.contains(date)) out.field("selected", true);
      }
      out.endObject();
    }
  }

  /**
   * @param selected The dates selected, each with a file.
   * @param days     The files of the days of the period.
   * @return the summaries of the days selected, in order of date, leaving out a file deleted since
   *     it was listed; or {@code null} when too many log files are being read.
   */
  private static @Nullable List<RequestTrend> load(Set<LocalDate> selected, Map<LocalDate, LogFile> days) {
    ZoneId zone = ZoneId.systemDefault();
    List<RequestTrend> trends = new ArrayList<>();
    for (LocalDate date : selected) {
      try {
        RequestTrend trend = GetRequestTrend.load(days.get(date), zone);
        if (trend == null) return null;
        trends.add(trend);
      } catch (NoSuchFileException ex) {
        // Deleted since it was listed: left out
      } catch (IOException ex) {
        throw new UncheckedIOException(ex);
      }
    }
    return trends;
  }

  /**
   * @param values The dates selected.
   * @param days   The files of the days of the period.
   * @return the dates of the period with a file among them: at most {@value #PERIOD}.
   */
  static TreeSet<LocalDate> selected(@Nullable List<String> values, Map<LocalDate, LogFile> days) {
    TreeSet<LocalDate> selected = new TreeSet<>();
    if (values == null) return selected;
    for (String value : values) {
      try {
        LocalDate date = LocalDate.parse(value.trim());
        if (days.containsKey(date)) selected.add(date);
      } catch (DateTimeParseException ex) {
        // Not a date: ignored
      }
    }
    return selected;
  }

}
