package org.pageseeder.bzadmin.log;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;

import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.OutputWriter.ContextOption;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;
import org.pageseeder.bzadmin.log.LogFiles.LogSource;

/**
 * Lists the log files that can be read (see {@link LogFiles}), with the XML of Bastille's
 * {@code ListAvailableLogFiles} and the ID of each file.
 *
 * <pre>{@code
 * <log-files origin="detected" today="2026-10-23">
 *   <log-directory name="logs" path="/var/log/app" total="2" truncated="false">
 *     <log-file id="0123456789abcdef" name="app.log" size="1234" datetime="2026-10-23T01:02:03Z"/>
 *   </log-directory>
 *   <log-file id="..." name="server.out" size="..." datetime="..."/>
 * </log-files>
 * }</pre>
 *
 * <p>{@code today} is the date in the zone of the server (the JVM default), in which log files are
 * rotated and named.
 *
 * <p>{@code compressed="true"} marks a gzip archive ({@code *.log.gz}); its {@code size} is its size on
 * disk. An archive modified in the last {@value #RECENT_DAYS} days also has {@code reported-size}, the
 * uncompressed size from its gzip trailer when it is plausible (see {@link ArchiveSizes}): only its last
 * four bytes are read, and the size is kept while the file does not change. Other archives are not opened.
 *
 * <p>{@code origin} is {@code configured} (the global property {@value LogFiles#PROPERTY}),
 * {@code detected} (the file appenders of logback) or {@code none}. A registered file is a
 * {@code log-file} without a directory; a directory or file that does not exist is left out.
 *
 * <p>In JSON: {@code {"origin": "detected", "directories": [{"name": ..., "files": [...]}], "files": [...]}}.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 */
public final class ListLogFiles implements Generator {

  /** The archives modified this many days ago or since have their uncompressed size reported. */
  static final int RECENT_DAYS = 32;

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    LogFiles logs = LogFiles.fromSettings();
    List<LogSource> sources = logs.list();
    out.startObject("log-files");
    out.field("origin", logs.origin().toString());
    out.field("today", LocalDate.now(ZoneId.systemDefault()).toString());
    long since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(RECENT_DAYS);
    out.startArray("directories", ContextOption.JSON_ONLY);
    for (LogSource source : sources) {
      if (!source.isDirectory()) continue;
      out.startObject("log-directory");
      out.field("name", source.name());
      out.field("path", source.path().toString());
      out.field("total", source.total());
      out.field("truncated", source.truncated());
      out.startArray("files", ContextOption.JSON_ONLY);
      for (LogFile file : source.files()) toOutput(file, since, out);
      out.endArray();
      out.endObject();
    }
    out.endArray();
    out.startArray("files", ContextOption.JSON_ONLY);
    for (LogSource source : sources) {
      if (!source.isDirectory()) for (LogFile file : source.files()) toOutput(file, since, out);
    }
    out.endArray();
    out.endObject();
    return Response.ok();
  }

  private static void toOutput(LogFile file, long since, OutputWriter out) {
    out.startObject("log-file");
    out.field("id", file.id());
    out.field("name", file.name());
    out.field("size", file.size());
    out.field("datetime", Instant.ofEpochMilli(file.modified()).toString());
    if (file.compressed()) {
      out.field("compressed", true);
      OptionalLong reported = file.modified() >= since ? ArchiveSizes.reported(file) : OptionalLong.empty();
      if (reported.isPresent()) out.field("reported-size", reported.getAsLong());
    }
    out.endObject();
  }

}
