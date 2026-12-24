package org.pageseeder.bzadmin.log;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.bzadmin.log.GzipReader.Stop;

import org.jspecify.annotations.Nullable;

/**
 * The summary of a request log for trends: the requests counted in 5-minute buckets, and the active
 * clients of each hour as {@link ClientSketch sketches}. It is made by a {@link TrendCounter} and
 * cannot change, so that it can be kept in {@link RequestTrends} and written by several requests.
 * It holds only counts and sketches: no line, address, path or User Agent.
 *
 * <p>Beta: the format may change while the Trends view is developed.
 */
@Beta
final class RequestTrend {

  /** The seconds of a bucket. */
  static final int STEP = 300;

  /** The counts of a bucket, in this order. */
  static final int COUNT = 0;
  static final int COUNT_2XX = 1;
  static final int COUNT_5XX = 4;
  static final int BYTES = 5;
  static final int ROBOTS = 6;
  static final int FIELDS = 7;

  final String id;

  final String name;

  /** The size of the file when it was opened; for an archive, its size on disk. */
  final long size;

  /** The bytes read; for an archive, the uncompressed bytes. */
  final long read;

  /** Where reading began: more than 0 when the start of a large text file was not read. */
  final long from;

  final boolean compressed;

  /** Why reading an archive stopped before its end, or {@code null}. */
  final @Nullable Stop stopped;

  final long lines;

  final long recognized;

  /** The requests whose time does not parse. */
  final long noTime;

  /** The requests not counted in a bucket, because too many buckets or hours are kept. */
  final long outside;

  final @Nullable OffsetDateTime first;

  final @Nullable OffsetDateTime last;

  /** The time zone of the hours. */
  final ZoneId zone;

  /** The internal address of more than half of the requests, as a proxy's, or {@code null}. */
  final @Nullable String proxy;

  /** The start of each bucket in seconds from the epoch, in order. */
  private final long[] bucketStarts;

  /** The counts of each bucket, {@value #FIELDS} per bucket, in the order of the starts. */
  private final long[] bucketCounts;

  /** The start of each hour in the zone with clients, in seconds from the epoch, in order. */
  private final long[] hourStarts;

  /** The sketch of each hour, in the order of the starts. */
  private final byte[][] sketches;

  RequestTrend(Builder b) {
    this.id = b.id;
    this.name = b.name;
    this.size = b.size;
    this.read = b.read;
    this.from = b.from;
    this.compressed = b.compressed;
    this.stopped = b.stopped;
    this.lines = b.lines;
    this.recognized = b.recognized;
    this.noTime = b.noTime;
    this.outside = b.outside;
    this.first = b.first;
    this.last = b.last;
    this.zone = b.zone;
    this.proxy = b.proxy;
    this.bucketStarts = b.bucketStarts;
    this.bucketCounts = b.bucketCounts;
    this.hourStarts = b.hourStarts;
    this.sketches = b.sketches;
  }

  /**
   * @return whether the whole file was read, and every request with a time is in a bucket.
   */
  boolean complete() {
    return this.from == 0 && this.stopped == null && this.outside == 0;
  }

  int buckets() {
    return this.bucketStarts.length;
  }

  /** @return the start of a bucket, in seconds from the epoch. */
  long bucketStart(int bucket) {
    return this.bucketStarts[bucket];
  }

  /** @return a count of a bucket, such as {@link #COUNT} or {@link #BYTES}. */
  long bucketCount(int bucket, int field) {
    return this.bucketCounts[bucket * FIELDS + field];
  }

  int hours() {
    return this.hourStarts.length;
  }

  /** @return the start of an hour with clients, in seconds from the epoch. */
  long hourStart(int hour) {
    return this.hourStarts[hour];
  }

  /** @return the registers of the sketch of an hour, a copy. */
  byte[] sketch(int hour) {
    return this.sketches[hour].clone();
  }

  /** @return the registers of the sketch of an hour in Base64. */
  String sketchBase64(int hour) {
    return Base64.getEncoder().encodeToString(this.sketches[hour]);
  }

  /** @return the estimated active clients of an hour. */
  long hourEstimate(int hour) {
    return ClientSketch.estimate(this.sketches[hour]);
  }

  /** @return about the bytes of memory it takes, for the limit of the cache. */
  long memory() {
    long bytes = 256 + 2L * (this.id.length() + this.name.length());
    if (this.proxy != null) bytes += 48 + 2L * this.proxy.length();
    bytes += 16 + 8L * this.bucketStarts.length;
    bytes += 16 + 8L * this.bucketCounts.length;
    bytes += 16 + 8L * this.hourStarts.length;
    bytes += 16 + this.sketches.length * (24L + ClientSketch.REGISTER_COUNT);
    return bytes;
  }

  /** The values of a trend, from {@link TrendCounter}. */
  static final class Builder {
    String id = "";
    String name = "";
    long size;
    long read;
    long from;
    boolean compressed;
    @Nullable Stop stopped;
    long lines;
    long recognized;
    long noTime;
    long outside;
    @Nullable OffsetDateTime first;
    @Nullable OffsetDateTime last;
    ZoneId zone = ZoneOffset.UTC;
    @Nullable String proxy;
    long[] bucketStarts = new long[0];
    long[] bucketCounts = new long[0];
    long[] hourStarts = new long[0];
    byte[][] sketches = new byte[0][];
  }

}
