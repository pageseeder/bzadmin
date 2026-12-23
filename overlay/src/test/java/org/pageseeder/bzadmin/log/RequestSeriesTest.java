package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class RequestSeriesTest {

  @TempDir
  Path dir;

  @Test
  void readsTheDateAndPatternOfARequestLog() {
    RequestSeries.Dated dated = RequestSeries.dated("2026_12_09.request.log.gz");
    assertEquals(LocalDate.of(2026, 12, 9), dated.date);
    assertEquals("*.request.log", dated.pattern);
    assertEquals("access.*.log", RequestSeries.dated("access.2026-12-09.log").pattern);
    assertEquals(LocalDate.of(2026, 3, 1), RequestSeries.dated("request.2026_02_31.2026_03_01.log").date, "The first valid date");
    assertNull(RequestSeries.dated("app.2026-12-09.log"), "Not a request log");
    assertNull(RequestSeries.dated("request.log"), "No date");
  }

  @Test
  void groupsTheFilesOfADirectoryByTheirNameWithoutTheDate() throws Exception {
    for (String name : Arrays.asList("2026_12_08.request.log.gz", "2026_12_08.request.log", "2026_12_09.request.log",
        "access.2026-12-01.log", "app.2026-12-09.log", "request.log")) {
      Files.write(this.dir.resolve(name), new byte[] {'x', '\n'});
    }
    List<RequestSeries> series = RequestSeries.of(LogFiles.of(List.of(this.dir)).list());
    String name = this.dir.getFileName().toString();
    assertEquals(List.of(name + "/*.request.log", name + "/access.*.log"),
        series.stream().map(RequestSeries::key).sorted().collect(Collectors.toList()));
    RequestSeries requests = RequestSeries.find(series, null);
    assertEquals(name + "/*.request.log", requests.key(), "The most recent file");
    assertEquals(2, requests.days().size());
    assertEquals("2026_12_08.request.log", requests.days().get(LocalDate.of(2026, 12, 8)).name(), "A text file rather than an archive");
    assertEquals(LocalDate.of(2026, 12, 9), requests.last());
    RequestSeries access = RequestSeries.find(series, name + "/access.*.log");
    assertSame(series.get(series.indexOf(access)), access);
    assertEquals(LocalDate.of(2026, 12, 1), access.last());
  }

}
