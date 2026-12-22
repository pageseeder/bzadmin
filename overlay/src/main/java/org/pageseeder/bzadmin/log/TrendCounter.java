package org.pageseeder.bzadmin.log;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.pageseeder.berlioz.Beta;
import org.pageseeder.bzadmin.log.LogFiles.LogFile;

import org.jspecify.annotations.Nullable;

/**
 * Counts the lines of a request log for a {@link RequestTrend}, with bounded memory: at most
 * {@value #MAX_BUCKETS} buckets of {@value RequestTrend#STEP} seconds (15 days), at most
 * {@value #MAX_HOURS} hours with a sketch of their clients, and the counts of at most
 * {@value #MAX_INTERNAL} internal addresses to recognize a proxy. Nothing else of the lines is kept.
 *
 * <p>A request is counted in the bucket in which its time falls, whatever the file. A request whose
 * bucket or hour cannot be kept is counted in {@code outside} only. An active client is a distinct
 * pair of address and User Agent in an hour of the zone, robots and tools excluded
 * ({@link AgentGroup.Kind#BOT} and {@link AgentGroup.Kind#TOOL}); without a User Agent field (NCSA),
 * the address alone.
 *
 * <p>Beta: the format may change while the Trends view is developed.
 */
@Beta
final class TrendCounter implements RequestSink {

  /** The most buckets kept: 15 days. */
  static final int MAX_BUCKETS = 4320;

  /** The most hours with clients kept: 15 days. */
  static final int MAX_HOURS = 360;

  /** The most internal addresses counted, to recognize a proxy. */
  static final int MAX_INTERNAL = 256;

  private final ZoneId zone;

  private long lines = 0;

  private long recognized = 0;

  private long noTime = 0;

  private long outside = 0;

  private @Nullable OffsetDateTime first;

  private @Nullable OffsetDateTime last;

  /**
   * The counts by bucket (seconds from the epoch / step): {@value RequestTrend#FIELDS} counts, then
   * the start of the hour of the bucket in the zone, so that it is computed once per bucket. Every
   * offset in use is a multiple of 15 minutes, so a bucket is in one hour.
   */
  private final Map<Long, long[]> buckets = new HashMap<>();

  /** The sketch of each hour by its start in seconds from the epoch, created with its first client. */
  private final Map<Long, ClientSketch> hours = new HashMap<>();

  /** The hours of the buckets kept, whether they have clients or not. */
  private final Set<Long> hoursKept = new HashSet<>();

  /** The requests by internal address, for the proxy. */
  private final Map<String, long[]> internal = new HashMap<>();

  private final AgentGroup.Cache groups = new AgentGroup.Cache();

  /** The last address and whether it is internal: a proxy's repeats. */
  private @Nullable String lastAddress;

  private boolean lastInternal;

  /**
   * @param zone The time zone of the hours: that of the server.
   */
  TrendCounter(ZoneId zone) {
    this.zone = zone;
  }

  @Override
  public void add(String line, boolean cut, long n) {
    this.lines++;
    RequestLine request = cut ? null : RequestLine.parse(line);
    if (request == null) return;
    this.recognized++;
    countInternal(request.address);
    OffsetDateTime time = request.time;
    if (time == null) {
      this.noTime++;
      return;
    }
    long second = time.toEpochSecond();
    long[] bucket = bucket(Math.floorDiv(second, RequestTrend.STEP));
    if (bucket == null) {
      this.outside++;
      return;
    }
    Instant instant = time.toInstant();
    if (this.first == null || instant.isBefore(this.first.toInstant())) this.first = time;
    if (this.last == null || !instant.isBefore(this.last.toInstant())) this.last = time;
    bucket[RequestTrend.COUNT]++;
    int type = request.status / 100;
    if (type >= 2 && type <= 5) bucket[RequestTrend.COUNT_2XX + type - 2]++;
    if (request.bytes > 0) bucket[RequestTrend.BYTES] += request.bytes;
    AgentGroup.Kind kind = request.agent != null ? this.groups.of(request.agent).kind : AgentGroup.Kind.NONE;
    if (kind == AgentGroup.Kind.BOT || kind == AgentGroup.Kind.TOOL) {
      bucket[RequestTrend.ROBOTS]++;
    } else {
      this.hours.computeIfAbsent(bucket[RequestTrend.FIELDS], h -> new ClientSketch()).add(request.address, request.agent);
    }
  }

  /** @return the counts of a bucket, created if it and its hour can be kept, otherwise {@code null}. */
  private long @Nullable [] bucket(long index) {
    long[] bucket = this.buckets.get(index);
    if (bucket != null) return bucket;
    if (this.buckets.size() >= MAX_BUCKETS) return null;
    long hour = hourStart(index * RequestTrend.STEP);
    if (!this.hoursKept.contains(hour)) {
      if (this.hoursKept.size() >= MAX_HOURS) return null;
      this.hoursKept.add(hour);
    }
    bucket = new long[RequestTrend.FIELDS + 1];
    bucket[RequestTrend.FIELDS] = hour;
    this.buckets.put(index, bucket);
    return bucket;
  }

  /** @return the start of the hour of an instant in the zone, in seconds from the epoch. */
  private long hourStart(long second) {
    return Instant.ofEpochSecond(second).atZone(this.zone).truncatedTo(ChronoUnit.HOURS).toEpochSecond();
  }

  private void countInternal(String address) {
    if (!address.equals(this.lastAddress)) {
      IpAddress ip = IpAddress.parse(address);
      this.lastAddress = address;
      this.lastInternal = ip != null && ip.isInternal();
    }
    if (!this.lastInternal) return;
    long[] count = this.internal.get(address);
    if (count != null) count[0]++;
    else if (this.internal.size() < MAX_INTERNAL) this.internal.put(address, new long[]{1});
  }

  /**
   * @return the internal address of more than half of the recognized requests, as a proxy's is when
   *   the container does not apply the forwarded headers before logging; otherwise {@code null}.
   */
  @Nullable String proxy() {
    for (Map.Entry<String, long[]> e : this.internal.entrySet()) {
      if (e.getValue()[0] * 2 > this.recognized) return e.getKey();
    }
    return null;
  }

  long lines() {
    return this.lines;
  }

  long recognized() {
    return this.recognized;
  }

  /**
   * @param file The file read.
   * @param scan How it was read.
   * @return the summary of the lines counted.
   */
  RequestTrend toTrend(LogFile file, RequestScan scan) {
    RequestTrend.Builder b = new RequestTrend.Builder();
    b.id = file.id();
    b.name = file.name();
    b.size = scan.size;
    b.read = scan.read;
    b.from = scan.from;
    b.compressed = file.compressed();
    b.stopped = scan.stopped;
    b.lines = this.lines;
    b.recognized = this.recognized;
    b.noTime = this.noTime;
    b.outside = this.outside;
    b.first = this.first;
    b.last = this.last;
    b.zone = this.zone;
    b.proxy = proxy();
    long[] starts = new long[this.buckets.size()];
    int i = 0;
    for (long index : this.buckets.keySet()) starts[i++] = index;
    Arrays.sort(starts);
    long[] counts = new long[starts.length * RequestTrend.FIELDS];
    for (int j = 0; j < starts.length; j++) {
      System.arraycopy(this.buckets.get(starts[j]), 0, counts, j * RequestTrend.FIELDS, RequestTrend.FIELDS);
      starts[j] *= RequestTrend.STEP;
    }
    b.bucketStarts = starts;
    b.bucketCounts = counts;
    long[] hourStarts = new long[this.hours.size()];
    i = 0;
    for (long hour : this.hours.keySet()) hourStarts[i++] = hour;
    Arrays.sort(hourStarts);
    byte[][] sketches = new byte[hourStarts.length][];
    for (int j = 0; j < hourStarts.length; j++) sketches[j] = this.hours.get(hourStarts[j]).registers();
    b.hourStarts = hourStarts;
    b.sketches = sketches;
    return new RequestTrend(b);
  }

}
