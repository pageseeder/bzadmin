package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.util.zip.CRC32;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Decompresses a gzip file (RFC 1952) from its start, with a bound on the compressed bytes read.
 *
 * <p>A file can hold several gzip members, one after the other; their uncompressed bytes follow
 * each other. Each member's CRC-32 and length are checked at its end. Bytes after the last member
 * that do not start another one are ignored, as {@code gzip} and the JDK's {@code GZIPInputStream}
 * do.
 *
 * <p>Not {@code GZIPInputStream}: it reads the next member by calling itself, so a file of many
 * empty members overflows the stack, and it reports a file cut short and a corrupt one alike. Here,
 * reading stops with a {@link Stopped} that says why.
 *
 * <p>Only the bytes up to the size of the file when the reader is created are read. The reader
 * does not close the channel; {@link #close()} releases the inflater.
 */
final class GzipReader implements AutoCloseable {

  /** Why a read stopped before the end of the file. */
  enum Stop {

    /** The uncompressed bytes reached their limit (set by the caller, never thrown here). */
    OUTPUT_LIMIT,

    /** The compressed bytes read reached their limit. */
    INPUT_LIMIT,

    /** The file ends inside a member: it may still be being compressed, or it was cut short. */
    ENDS_EARLY,

    /** Not gzip, or the data or a member's checksum or length is wrong. */
    INVALID;

    @Override
    public String toString() {
      return name().toLowerCase().replace('_', '-');
    }
  }

  /** Thrown when reading cannot continue to the end of the file. */
  static final class Stopped extends IOException {

    private static final long serialVersionUID = 1L;

    private final transient Stop reason;

    Stopped(Stop reason, String message) {
      super(message);
      this.reason = reason;
    }

    Stop reason() {
      return this.reason;
    }
  }

  private static final int BUFFER_SIZE = 64 * 1024;

  // Header flags (RFC 1952, 2.3.1)
  private static final int FHCRC = 2;
  private static final int FEXTRA = 4;
  private static final int FNAME = 8;
  private static final int FCOMMENT = 16;
  private static final int RESERVED = 0xE0;

  private final SeekableByteChannel channel;

  /** The number of bytes of the file that can be read: its size, or the input limit if smaller. */
  private final long readable;

  /** Whether the file has more bytes than the input limit. */
  private final boolean limited;

  private final ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE);

  private final Inflater inflater = new Inflater(true);

  private final CRC32 crc = new CRC32();

  /** The number of bytes read from the file. */
  private long fetched = 0;

  /** The uncompressed bytes of the current member, for its length check. */
  private long memberLength = 0;

  /** Whether the reader is inside a member's compressed data. */
  private boolean inMember = false;

  /** Whether at least one member was read. */
  private boolean started = false;

  /** Whether the last member ended and no other follows. */
  private boolean done = false;

  /**
   * @param channel  The file; it is read from its start.
   * @param maxInput The maximum number of compressed bytes to read.
   */
  GzipReader(SeekableByteChannel channel, long maxInput) throws IOException {
    this.channel = channel;
    long size = channel.size();
    this.readable = Math.min(size, maxInput);
    this.limited = size > maxInput;
    channel.position(0);
    // Empty: nothing to read yet
    this.buffer.flip();
  }

  /**
   * Reads uncompressed bytes.
   *
   * @return the number of bytes read, at least 1 when {@code length} is positive, or -1 at the end
   *   of the file.
   * @throws Stopped if the file cannot be read further.
   */
  int read(byte[] bytes, int offset, int length) throws IOException {
    if (length == 0) return 0;
    while (!this.done) {
      if (!this.inMember && !startMember()) {
        this.done = true;
        break;
      }
      int n = inflate(bytes, offset, length);
      if (n > 0) return n;
      // The member's data ended
      endMember();
    }
    return -1;
  }

  /**
   * @return the number of compressed bytes read from the file.
   */
  long compressedRead() {
    return this.fetched;
  }

  @Override
  public void close() {
    this.inflater.end();
  }

  /**
   * Reads the header of the next member.
   *
   * @return whether a member starts; {@code false} at the end of the file, or when the bytes after
   *   a member are not a gzip header.
   */
  private boolean startMember() throws IOException {
    if (this.started && !hasMore()) return false;
    int id1 = next();
    // A single byte after the last member is trailing data, not a member cut short
    if (this.started && !hasMore()) return false;
    int id2 = next();
    if (id1 != 0x1F || id2 != 0x8B) {
      if (this.started) return false;
      throw new Stopped(Stop.INVALID, "Not in gzip format");
    }
    if (next() != 8) throw new Stopped(Stop.INVALID, "Unsupported compression method");
    int flags = next();
    if ((flags & RESERVED) != 0) throw new Stopped(Stop.INVALID, "Reserved header flags");
    // Modification time, extra flags, operating system
    skip(6);
    if ((flags & FEXTRA) != 0) skip(next() | (next() << 8));
    if ((flags & FNAME) != 0) skipString();
    if ((flags & FCOMMENT) != 0) skipString();
    if ((flags & FHCRC) != 0) skip(2);
    this.inflater.reset();
    this.crc.reset();
    this.memberLength = 0;
    this.inMember = true;
    this.started = true;
    return true;
  }

  /**
   * @return the number of bytes inflated, or 0 when the member's data ended.
   */
  private int inflate(byte[] bytes, int offset, int length) throws IOException {
    while (true) {
      if (this.inflater.needsInput()) {
        // Bytes left after the header, else more of the file
        if (!this.buffer.hasRemaining()) fill();
        this.inflater.setInput(this.buffer.array(), this.buffer.position(), this.buffer.remaining());
      }
      int n;
      try {
        n = this.inflater.inflate(bytes, offset, length);
      } catch (DataFormatException ex) {
        throw new Stopped(Stop.INVALID, "Invalid compressed data");
      }
      // What the inflater has not used stays in the buffer for the trailer
      this.buffer.position(this.buffer.limit() - this.inflater.getRemaining());
      if (n > 0) {
        this.crc.update(bytes, offset, n);
        this.memberLength += n;
        return n;
      }
      if (this.inflater.finished()) return 0;
      if (this.inflater.needsDictionary()) throw new Stopped(Stop.INVALID, "Invalid compressed data");
    }
  }

  /**
   * Checks the trailer of a member: its CRC-32 and uncompressed length (modulo 2^32).
   */
  private void endMember() throws IOException {
    long checksum = readInt();
    long length = readInt();
    if (checksum != this.crc.getValue()) throw new Stopped(Stop.INVALID, "Wrong checksum");
    if (length != (this.memberLength & 0xFFFF_FFFFL)) throw new Stopped(Stop.INVALID, "Wrong length");
    this.inMember = false;
  }

  private long readInt() throws IOException {
    return next() | (next() << 8) | (next() << 16) | ((long) next() << 24);
  }

  private void skip(int count) throws IOException {
    for (int i = 0; i < count; i++) next();
  }

  private void skipString() throws IOException {
    while (next() != 0) {
      // Up to the zero byte that ends it
    }
  }

  /**
   * @return the next byte of the file, from 0 to 255.
   * @throws Stopped if the file ends or the input limit is reached.
   */
  private int next() throws IOException {
    if (!this.buffer.hasRemaining()) fill();
    return this.buffer.get() & 0xFF;
  }

  /**
   * @return whether the file has more bytes that can be read, or the input limit hides them.
   */
  private boolean hasMore() throws IOException {
    if (this.buffer.hasRemaining()) return true;
    if (this.fetched < this.readable) return true;
    // More bytes, past the limit
    if (this.limited) throw new Stopped(Stop.INPUT_LIMIT, "Input limit reached");
    return false;
  }

  /**
   * Reads more bytes of the file into the empty buffer.
   *
   * @throws Stopped if there are none.
   */
  private void fill() throws IOException {
    if (this.fetched >= this.readable) {
      if (this.limited) throw new Stopped(Stop.INPUT_LIMIT, "Input limit reached");
      throw new Stopped(Stop.ENDS_EARLY, "Unexpected end of file");
    }
    this.buffer.clear();
    this.buffer.limit((int) Math.min(BUFFER_SIZE, this.readable - this.fetched));
    int n = this.channel.read(this.buffer);
    this.buffer.flip();
    // Truncated while it is read
    if (n <= 0) throw new Stopped(Stop.ENDS_EARLY, "Unexpected end of file");
    this.fetched += n;
  }

}
