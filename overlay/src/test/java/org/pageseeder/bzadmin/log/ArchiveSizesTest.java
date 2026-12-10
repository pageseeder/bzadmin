package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.OptionalLong;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

/**
 * The uncompressed size of an archive from its gzip trailer, when plausible, kept until the file changes.
 */
final class ArchiveSizesTest {

  @TempDir
  Path dir;

  @BeforeEach
  void clear() {
    ArchiveSizes.clear();
  }

  @Test
  void readsTheSizeFromTheTrailer() throws IOException {
    String text = "line of a log\n".repeat(1000);
    write("app.2026-12-01.log.gz", gzip(text));
    assertEquals(OptionalLong.of(text.length()), ArchiveSizes.reported(file("app.2026-12-01.log.gz")));
  }

  @Test
  void reportsNothingForImplausibleSizes() throws IOException {
    // Not gzip
    write("text.log.gz", "not a gzip file, but long enough to have a trailer\n".getBytes(StandardCharsets.UTF_8));
    // Cut short: the last four bytes are compressed data, less than the size on disk here
    byte[] full = gzip("abcdefghijklmnopqrstuvwxyz0123456789".repeat(50) + "random " + Math.PI);
    byte[] cut = java.util.Arrays.copyOf(full, full.length - 8);
    cut[cut.length - 1] = 0;
    cut[cut.length - 2] = 0;
    cut[cut.length - 3] = 0;
    cut[cut.length - 4] = 1;
    write("cut.log.gz", cut);
    // Too small to be gzip
    write("tiny.log.gz", new byte[]{0x1f, (byte) 0x8b});
    for (String name : List.of("text.log.gz", "cut.log.gz", "tiny.log.gz")) {
      assertTrue(ArchiveSizes.reported(file(name)).isEmpty(), name);
    }
  }

  @Test
  void keepsTheSizeUntilTheFileChanges() throws IOException {
    Path path = write("app.2026-12-02.log.gz", gzip("one\n"));
    FileTime time = Files.getLastModifiedTime(path);
    assertEquals(OptionalLong.of(4), ArchiveSizes.reported(file("app.2026-12-02.log.gz")));
    // The same size and time: the size kept is reported, the file is not read again
    byte[] same = gzip("two\n");
    Files.write(path, same);
    Files.setLastModifiedTime(path, time);
    assertEquals(OptionalLong.of(4), ArchiveSizes.reported(file("app.2026-12-02.log.gz")));
    // Another size: read again
    Files.write(path, gzip("three\n"));
    assertEquals(OptionalLong.of(6), ArchiveSizes.reported(file("app.2026-12-02.log.gz")));
  }

  @Test
  void readsOnlyArchives() throws IOException {
    write("app.log", "plain text, long enough to have a trailer\n".getBytes(StandardCharsets.UTF_8));
    assertTrue(ArchiveSizes.reported(file("app.log")).isEmpty());
  }

  private Path write(String name, byte[] data) throws IOException {
    return Files.write(this.dir.resolve(name), data);
  }

  private LogFile file(String name) throws IOException {
    LogFiles files = LogFiles.of(List.of(this.dir));
    return files.list().get(0).files().stream().filter(f -> f.name().equals(name)).findFirst().orElseThrow();
  }

  private static byte[] gzip(String text) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
      out.write(text.getBytes(StandardCharsets.UTF_8));
    }
    return bytes.toByteArray();
  }
}
