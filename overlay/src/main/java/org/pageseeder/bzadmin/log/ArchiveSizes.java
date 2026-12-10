package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SeekableByteChannel;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;

import org.pageseeder.bzadmin.log.LogFiles.LogFile;

/**
 * The uncompressed size of a gzip archive as its trailer reports it ({@code ISIZE}, the last four bytes),
 * without decompressing it, so that the sizes of archives and text files can be compared.
 *
 * <p>It is a hint, not a measurement: {@code ISIZE} is the size modulo 4 GiB of the last gzip member
 * only. Logback writes one member, so it is exact for archives under 4 GiB that it wrote. A value
 * that compression cannot give (less than the size on disk, or more than deflate's largest ratio of
 * it) is not reported, nor is the size of a file that does not start like gzip.
 *
 * <p>Archives do not change once written, so the sizes are kept in memory, at most
 * {@value #MAX_ENTRIES}, by path, size and time last modified: a file that changes is read again.
 */
final class ArchiveSizes {

  /** The most sizes kept. */
  static final int MAX_ENTRIES = 4096;

  /** Deflate's largest ratio of output to input (about 1032:1), with room for headers. */
  private static final long MAX_RATIO = 1032;

  /** The smallest gzip file: a 10-byte header, an empty block and the 8-byte trailer. */
  private static final long MIN_SIZE = 20;

  private static final Map<String, Long> CACHE = new LinkedHashMap<>(256, 0.75f, true) {
    private static final long serialVersionUID = 1L;

    @Override
    protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
      return size() > MAX_ENTRIES;
    }
  };

  private ArchiveSizes() {
  }

  /**
   * @param file a compressed log file
   * @return the uncompressed size its trailer reports, if plausible.
   */
  static OptionalLong reported(LogFile file) {
    if (!file.compressed() || file.size() < MIN_SIZE) return OptionalLong.empty();
    String key = file.path() + "\u0000" + file.size() + "\u0000" + file.modified();
    Long cached;
    synchronized (CACHE) {
      cached = CACHE.get(key);
    }
    if (cached == null) {
      cached = read(file);
      synchronized (CACHE) {
        CACHE.put(key, cached);
      }
    }
    return cached < 0 ? OptionalLong.empty() : OptionalLong.of(cached);
  }

  /** @return the size from the trailer, or -1 when it is not plausible or cannot be read. */
  private static long read(LogFile file) {
    try (SeekableByteChannel channel = file.open()) {
      long size = channel.size();
      if (size < MIN_SIZE) return -1;
      ByteBuffer magic = ByteBuffer.allocate(2);
      readFully(channel, magic, 0);
      if ((magic.get(0) & 0xff) != 0x1f || (magic.get(1) & 0xff) != 0x8b) return -1;
      ByteBuffer trailer = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN);
      readFully(channel, trailer, size - 4);
      long isize = trailer.getInt(0) & 0xffff_ffffL;
      return isize >= size - MIN_SIZE && isize <= size * MAX_RATIO ? isize : -1;
    } catch (IOException ex) {
      return -1;
    }
  }

  private static void readFully(SeekableByteChannel channel, ByteBuffer buffer, long position) throws IOException {
    channel.position(position);
    while (buffer.hasRemaining()) {
      if (channel.read(buffer) < 0) throw new IOException("Unexpected end of file");
    }
  }

  /** Forgets the sizes kept, for tests. */
  static void clear() {
    synchronized (CACHE) {
      CACHE.clear();
    }
  }
}
