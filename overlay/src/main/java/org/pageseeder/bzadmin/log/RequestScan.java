package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;
import org.pageseeder.bzadmin.log.GzipReader.Stop;
import org.pageseeder.bzadmin.log.GzipReader.Stopped;

/**
 * Reads the lines of a request log into {@link RequestStats}, with bounded work: the last bytes of a
 * text file, or an archive from its start up to its limits. Lines are split at line feeds, without
 * a carriage return before it, decoded as UTF-8 (malformed input is replaced) and cut at a number of
 * characters; nothing is kept but what the stats keep.
 */
final class RequestScan {

  private static final int BUFFER_SIZE = 64 * 1024;

  /** The size of the file when it was opened; for an archive, its size on disk. */
  final long size;

  /** Where reading began: the start of the first line read. */
  final long from;

  /** The bytes read; for an archive, the uncompressed bytes. */
  final long read;

  /** Why reading an archive stopped before its end, or {@code null}. */
  final @Nullable Stop stopped;

  /** The uncompressed size, when an archive was read to its end, or -1. */
  final long uncompressedSize;

  /** The uncompressed size in the gzip trailer after a limit, when larger than the bytes read, or -1. */
  final long reportedSize;

  private RequestScan(long size, long from, long read, @Nullable Stop stopped, long uncompressedSize, long reportedSize) {
    this.size = size;
    this.from = from;
    this.read = read;
    this.stopped = stopped;
    this.uncompressedSize = uncompressedSize;
    this.reportedSize = reportedSize;
  }

  /**
   * @return whether reading began after the start of the file.
   */
  boolean partial() {
    return this.from > 0;
  }

  /**
   * Reads the last lines of a text file, up to its size when opened. A last line without a line feed
   * is being written: it is not read.
   *
   * @param channel       The file; it is not closed.
   * @param maxBytes      The most bytes to read, the last ones; the first line is dropped when it starts before them.
   * @param maxLineLength The most characters of a line; a longer line is cut.
   */
  static RequestScan text(SeekableByteChannel channel, RequestStats stats, long maxBytes, int maxLineLength) throws IOException {
    long size = channel.size();
    long start = Math.max(0, size - maxBytes);
    // Starts in the middle of a line, unless the byte before is a line feed
    boolean partial = start > 0 && !endsLine(channel, start);
    Splitter splitter = new Splitter(stats, maxLineLength, start == 0, partial, start);
    ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE);
    long position = start;
    channel.position(start);
    while (position < size) {
      buffer.clear();
      buffer.limit((int) Math.min(BUFFER_SIZE, size - position));
      int n = channel.read(buffer);
      // Truncated while it is read
      if (n < 0) break;
      splitter.split(buffer.array(), n);
      position += n;
    }
    long from = splitter.firstLine >= 0 ? splitter.firstLine : position;
    return new RequestScan(size, from, position - start, null, -1, -1);
  }

  /**
   * Reads a gzip archive from its start. The last line is complete, even without a line feed.
   *
   * @param maxOutput The most uncompressed bytes to read.
   * @param maxInput  The most compressed bytes to read.
   */
  static RequestScan compressed(SeekableByteChannel channel, RequestStats stats, int maxLineLength, long maxOutput, long maxInput)
      throws IOException {
    long size = channel.size();
    Splitter splitter = new Splitter(stats, maxLineLength, true, false, 0);
    byte[] bytes = new byte[BUFFER_SIZE];
    long position = 0;
    boolean end = false;
    @Nullable Stop stopped = null;
    try (GzipReader gzip = new GzipReader(channel, maxInput)) {
      while (!end && stopped == null) {
        if (position >= maxOutput) {
          // Stopped only if there is more
          if (gzip.read(new byte[1], 0, 1) < 0) end = true;
          else stopped = Stop.OUTPUT_LIMIT;
        } else {
          int n = gzip.read(bytes, 0, (int) Math.min(BUFFER_SIZE, maxOutput - position));
          if (n < 0) {
            end = true;
          } else {
            splitter.split(bytes, n);
            position += n;
          }
        }
      }
    } catch (Stopped ex) {
      stopped = ex.reason();
    }
    splitter.finish();
    long reported = stopped == Stop.OUTPUT_LIMIT || stopped == Stop.INPUT_LIMIT ? LogTail.reportedSize(channel) : -1;
    return new RequestScan(size, 0, position, stopped, end ? position : -1, reported > position ? reported : -1);
  }

  /**
   * @return whether the byte before this position is a line feed.
   */
  private static boolean endsLine(SeekableByteChannel channel, long position) throws IOException {
    ByteBuffer previous = ByteBuffer.allocate(1);
    channel.position(position - 1);
    return channel.read(previous) == 1 && previous.get(0) == '\n';
  }

  /**
   * Splits bytes at line feeds into the stats.
   */
  private static final class Splitter {

    private final RequestStats stats;

    private final int maxLineLength;

    /** The bytes of the current line that can make the characters kept (4 bytes per character). */
    private final byte[] line;

    private int length = 0;

    /** Whether the current line has more bytes than those kept. */
    private boolean overflow = false;

    /** Whether the current line started before the bytes read: it is dropped. */
    private boolean partial;

    /** Whether line numbers are known: reading began at the start of the file. */
    private final boolean numbered;

    private long n = 0;

    /** The position of the next byte. */
    private long position;

    /** The start of the first line read, or -1. */
    private long firstLine = -1;

    Splitter(RequestStats stats, int maxLineLength, boolean numbered, boolean partial, long start) {
      this.stats = stats;
      this.maxLineLength = maxLineLength;
      this.line = new byte[maxLineLength * 4];
      this.numbered = numbered;
      this.partial = partial;
      this.position = start;
      if (!partial) this.firstLine = start;
    }

    void split(byte[] bytes, int count) {
      int start = 0;
      for (int i = 0; i < count; i++) {
        if (bytes[i] == '\n') {
          append(bytes, start, i - start);
          this.position += i - start + 1;
          endLine();
          start = i + 1;
        }
      }
      append(bytes, start, count - start);
      this.position += count - start;
    }

    private void append(byte[] bytes, int start, int count) {
      int kept = Math.min(count, this.line.length - this.length);
      System.arraycopy(bytes, start, this.line, this.length, kept);
      this.length += kept;
      if (kept < count) this.overflow = true;
    }

    private void endLine() {
      if (this.partial) {
        this.partial = false;
        this.firstLine = this.position;
      } else {
        emit();
      }
      this.length = 0;
      this.overflow = false;
    }

    /** Counts the last line, without a line feed. */
    void finish() {
      if (this.length > 0 || this.overflow) emit();
    }

    private void emit() {
      int end = this.length;
      if (!this.overflow && end > 0 && this.line[end - 1] == '\r') end--;
      String text = new String(this.line, 0, end, StandardCharsets.UTF_8);
      boolean cut = this.overflow || text.length() > this.maxLineLength;
      if (this.numbered) this.n++;
      this.stats.add(cut ? RequestStats.cut(text, this.maxLineLength) : text, cut, this.numbered ? this.n : 0);
    }
  }

}
