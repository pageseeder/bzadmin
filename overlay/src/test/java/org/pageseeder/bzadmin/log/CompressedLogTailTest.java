package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.bzadmin.log.GzipReader.Stop;
import org.pageseeder.bzadmin.log.LogTail.Archive;

/**
 * The lines of a gzip archive: decompressed from its start, with line numbers, the lines before a
 * position, and bounded work, reporting why a read stopped.
 */
final class CompressedLogTailTest {

  private static final String ID = "0123456789abcdef";

  private static final long MB = 1024 * 1024;

  @TempDir
  Path dir;

  @Test
  void readsAnArchiveToItsEnd() throws Exception {
    String text = "one INFO\ntwo WARN\r\nthree";
    Path file = write(gzip(text));
    LogTail tail = read(file, null, 100);
    assertEquals(List.of("one INFO", "two WARN", "three"), tail.lines());
    assertEquals(1, tail.first());
    assertFalse(tail.truncated());
    assertFalse(tail.reset());
    assertFalse(tail.incomplete(), "The last line of an archive is complete");
    assertNull(tail.before());
    Archive archive = tail.archive();
    assertNotNull(archive);
    assertNull(archive.stopped());
    assertEquals(text.length(), archive.uncompressedSize());
    assertEquals(-1, archive.reportedSize());
    assertEquals(text.length(), tail.bytesRead());
  }

  @Test
  void numbersTheLastLinesAndReadsTheLinesBefore() throws Exception {
    Path file = write(gzip(numbered(1, 10)));
    LogTail tail = read(file, null, 3);
    assertEquals(List.of("8", "9", "10"), tail.lines());
    assertEquals(8, tail.first(), "Line numbers are always known");
    assertTrue(tail.truncated());
    LogCursor before = tail.before();
    assertNotNull(before);
    assertEquals(8, before.line(), "The number of the first line kept");
    LogTail earlier = read(file, before, 3);
    assertEquals(List.of("5", "6", "7"), earlier.lines());
    assertEquals(5, earlier.first());
    assertFalse(earlier.reset());
    assertNull(earlier.archive().stopped());
    assertEquals(-1, earlier.archive().uncompressedSize(), "Not read to the end");
    LogTail start = read(file, earlier.before(), 10);
    assertEquals(List.of("1", "2", "3", "4"), start.lines());
    assertNull(start.before(), "Nothing before the first line");
    assertTrue(read(file, new LogCursor(ID, 0, 1), 10).lines().isEmpty());
  }

  @Test
  void readsTheEndWhenTheLinesBeforeDoNotApply() throws Exception {
    Path file = write(gzip("one\ntwo\nthree\n"));
    // Replaced
    LogTail replaced = read(file, new LogCursor("fedcba9876543210", 4, 2), 100);
    assertTrue(replaced.reset());
    assertEquals(List.of("one", "two", "three"), replaced.lines());
    assertEquals(14, replaced.archive().uncompressedSize());
    // Not after a line feed
    LogTail misplaced = read(file, new LogCursor(ID, 5, 0), 100);
    assertTrue(misplaced.reset());
    assertEquals(List.of("one", "two", "three"), misplaced.lines());
    // Past the end
    LogTail past = read(file, new LogCursor(ID, 100, 0), 100);
    assertTrue(past.reset());
    assertEquals(List.of("one", "two", "three"), past.lines());
    assertEquals(14, past.archive().uncompressedSize());
  }

  @Test
  void readsEveryMember() throws Exception {
    Path file = write(concat(gzip("one\ntwo\n"), gzip(""), gzip("three\n")));
    LogTail tail = read(file, null, 100);
    assertEquals(List.of("one", "two", "three"), tail.lines());
    assertNull(tail.archive().stopped());
    assertEquals(14, tail.archive().uncompressedSize());
  }

  @Test
  void skipsTheOptionalHeaderFields() throws Exception {
    Path file = write(member("one\ntwo\n".getBytes(StandardCharsets.UTF_8), true));
    LogTail tail = read(file, null, 100);
    assertEquals(List.of("one", "two"), tail.lines());
    assertNull(tail.archive().stopped());
  }

  @Test
  void ignoresBytesAfterTheLastMember() throws Exception {
    Path file = write(concat(gzip("one\n"), new byte[100]));
    LogTail tail = read(file, null, 100);
    assertEquals(List.of("one"), tail.lines());
    assertNull(tail.archive().stopped());
    assertEquals(4, tail.archive().uncompressedSize());
    // A single byte, even the first of a gzip header, is not a member cut short
    for (byte b : new byte[] {0, '\n', 0x1F}) {
      LogTail one = read(write(concat(gzip("one\n"), new byte[] {b})), null, 100);
      assertNull(one.archive().stopped(), "Byte " + b);
      assertEquals(4, one.archive().uncompressedSize());
    }
  }

  @Test
  void cutsLongLines() throws Exception {
    Path file = write(gzip("x".repeat(100_000) + "\nend\n"));
    LogTail tail = read(file, null, 100, 4 * MB, 8192, 128 * MB, 16 * MB);
    assertEquals(8193, tail.lines().get(0).length());
    assertTrue(tail.lines().get(0).endsWith("…"));
    assertEquals("end", tail.lines().get(1));
  }

  @Test
  void keepsAtMostTheBytesAllowed() throws Exception {
    // 9 bytes per line, without the line feed
    Path file = write(gzip(numbered("line ", 1, 100)));
    LogTail tail = read(file, null, 1000, 30, 100, 128 * MB, 16 * MB);
    assertEquals(List.of("line 0098", "line 0099", "line 0100"), tail.lines());
    assertEquals(98, tail.first());
    assertTrue(tail.truncated());
  }

  @Test
  void stopsAtTheOutputLimit() throws Exception {
    // About 1 MB of text, compressed to a few kilobytes
    Path file = write(gzip("line\n".repeat(200_000)));
    LogTail tail = read(file, null, 10, 4 * MB, 100, 100_000, 16 * MB);
    Archive archive = tail.archive();
    assertEquals(Stop.OUTPUT_LIMIT, archive.stopped());
    assertEquals(100_000, tail.bytesRead());
    assertEquals(-1, archive.uncompressedSize());
    assertEquals(1_000_000, archive.reportedSize(), "From the trailer");
    assertEquals(10, tail.lines().size());
    assertEquals(19_991, tail.first(), "The lines before the limit");
    // A line cut by the limit is not shown as a whole line
    LogTail cut = read(file, null, 10, 4 * MB, 100, 100_002, 16 * MB);
    assertEquals(Stop.OUTPUT_LIMIT, cut.archive().stopped());
    assertEquals(Set.of("line"), Set.copyOf(cut.lines()));
    assertEquals(19_991, cut.first());
    // Exactly the limit: read to the end
    LogTail exact = read(file, null, 10, 4 * MB, 100, 1_000_000, 16 * MB);
    assertNull(exact.archive().stopped());
    assertEquals(1_000_000, exact.archive().uncompressedSize());
    assertEquals(-1, exact.archive().reportedSize());
  }

  @Test
  void stopsAtTheInputLimitOnEmptyMembers() throws Exception {
    // Over 2 MB of empty members, about 20 bytes each: no output, only input
    byte[] empty = gzip("");
    ByteArrayOutputStream members = new ByteArrayOutputStream();
    members.write(gzip("first\n"));
    for (int i = 0; i < 100_000; i++) members.write(empty);
    members.write(gzip("last\n"));
    Path file = write(members.toByteArray());
    LogTail limited = read(file, null, 10, 4 * MB, 100, 128 * MB, 64 * 1024);
    assertEquals(Stop.INPUT_LIMIT, limited.archive().stopped());
    assertEquals(List.of("first"), limited.lines());
    // Within the limit: every member, without recursion
    LogTail all = read(file, null, 10, 4 * MB, 100, 128 * MB, 16 * MB);
    assertNull(all.archive().stopped());
    assertEquals(List.of("first", "last"), all.lines());
  }

  @Test
  void reportsAnArchiveCutShort() throws Exception {
    byte[] whole = gzip(numbered(1, 50_000));
    Path file = write(Arrays.copyOf(whole, whole.length / 2));
    LogTail tail = read(file, null, 3);
    Archive archive = tail.archive();
    assertEquals(Stop.ENDS_EARLY, archive.stopped());
    assertEquals(-1, archive.uncompressedSize());
    assertEquals(-1, archive.reportedSize(), "Not a trailer");
    assertEquals(3, tail.lines().size(), "The lines before the cut");
    assertTrue(tail.first() > 1);
    // Cut in the header
    assertEquals(Stop.ENDS_EARLY, read(write(Arrays.copyOf(whole, 5)), null, 3).archive().stopped());
  }

  @Test
  void reportsInvalidArchives() throws Exception {
    LogTail text = read(write("one\ntwo\n".getBytes(StandardCharsets.UTF_8)), null, 100);
    assertEquals(Stop.INVALID, text.archive().stopped());
    assertTrue(text.lines().isEmpty());
    // A wrong checksum: the lines before the trailer are read
    byte[] bad = gzip("one\ntwo\n");
    bad[bad.length - 8] ^= 1;
    LogTail checksum = read(write(bad), null, 100);
    assertEquals(Stop.INVALID, checksum.archive().stopped());
    assertEquals(List.of("one", "two"), checksum.lines());
    // A wrong length
    byte[] length = gzip("one\n");
    length[length.length - 4] ^= 1;
    assertEquals(Stop.INVALID, read(write(length), null, 100).archive().stopped());
    // Corrupt data
    byte[] corrupt = gzip(numbered(1, 1000));
    for (int i = 10; i < 30; i++) corrupt[i] = (byte) 0xFF;
    assertEquals(Stop.INVALID, read(write(corrupt), null, 100).archive().stopped());
    // Another method than deflate
    byte[] method = gzip("one\n");
    method[2] = 7;
    assertEquals(Stop.INVALID, read(write(method), null, 100).archive().stopped());
    // Empty
    assertEquals(Stop.ENDS_EARLY, read(write(new byte[0]), null, 100).archive().stopped());
  }

  private static String numbered(int from, int to) {
    return numbered("", from, to);
  }

  private static String numbered(String prefix, int from, int to) {
    StringBuilder text = new StringBuilder();
    for (int i = from; i <= to; i++) {
      text.append(prefix.isEmpty() ? Integer.toString(i) : String.format("%s%04d", prefix, i)).append('\n');
    }
    return text.toString();
  }

  private static byte[] gzip(String text) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
      gzip.write(text.getBytes(StandardCharsets.UTF_8));
    }
    return bytes.toByteArray();
  }

  /**
   * @return a gzip member with every optional header field when {@code optional} is set.
   */
  private static byte[] member(byte[] data, boolean optional) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    out.write(new byte[]{0x1F, (byte) 0x8B, 8, (byte) (optional ? 2 | 4 | 8 | 16 : 0), 0, 0, 0, 0, 0, (byte) 255});
    if (optional) {
      // Extra field of 3 bytes, a name, a comment and a header CRC (not checked)
      out.write(new byte[]{3, 0, 'a', 'b', 'c'});
      out.write("app.log\0".getBytes(StandardCharsets.ISO_8859_1));
      out.write("comment\0".getBytes(StandardCharsets.ISO_8859_1));
      out.write(new byte[]{0x12, 0x34});
    }
    Deflater deflater = new Deflater(Deflater.DEFAULT_COMPRESSION, true);
    deflater.setInput(data);
    deflater.finish();
    byte[] buffer = new byte[1024];
    while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer));
    deflater.end();
    CRC32 crc = new CRC32();
    crc.update(data);
    writeInt(out, crc.getValue());
    writeInt(out, data.length);
    return out.toByteArray();
  }

  private static void writeInt(ByteArrayOutputStream out, long value) {
    for (int i = 0; i < 4; i++) out.write((int) (value >> (8 * i)) & 0xFF);
  }

  private static byte[] concat(byte[]... parts) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    for (byte[] part : parts) out.write(part);
    return out.toByteArray();
  }

  private Path write(byte[] content) throws IOException {
    Path file = Files.createTempFile(this.dir, "tail", ".log.gz");
    Files.write(file, content);
    return file;
  }

  private static LogTail read(Path file, @Nullable LogCursor before, int lines) throws IOException {
    return read(file, before, lines, 4 * MB, 100, 128 * MB, 16 * MB);
  }

  private static LogTail read(Path file, @Nullable LogCursor before, int lines, long bytes, int length, long maxOutput, long maxInput)
      throws IOException {
    try (SeekableByteChannel channel = Files.newByteChannel(file)) {
      return LogTail.readCompressed(channel, ID, before, lines, bytes, length, new LogTail.ArchiveLimits(maxOutput, maxInput));
    }
  }

}
