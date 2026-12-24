package org.pageseeder.bzadmin.log;

import java.util.Arrays;
import java.util.Base64;

import org.pageseeder.berlioz.Beta;

import org.jspecify.annotations.Nullable;

/**
 * An estimate of the number of distinct clients, with HyperLogLog: {@value #REGISTER_COUNT} registers of
 * one byte, and linear counting for small numbers. The standard error is about 3% whatever the
 * number, and the memory is fixed. It holds no client: only the largest rank seen in each register.
 *
 * <p>A key is hashed with 64-bit FNV-1a over its UTF-16 code units, then the finalizer of MurmurHash3
 * ({@code fmix64}) so that every bit depends on every character. The first {@value #PRECISION} bits
 * of the hash choose the register; the register keeps the largest position of the first 1 bit in
 * the other bits, from 1.
 *
 * <p>Sketches of the same precision are combined by keeping the largest value of each register, so
 * that a client in several sketches counts once. Only the merge and the estimate need to be the same
 * wherever sketches are read; the hash is only used here.
 *
 * <p>Beta: the format may change while the Trends view is developed.
 */
@Beta
final class ClientSketch {

  /** The bits of the hash that choose the register. */
  static final int PRECISION = 10;

  /** The number of registers, and of bytes. */
  static final int REGISTER_COUNT = 1 << PRECISION;

  /** The bias correction of HyperLogLog for {@value #REGISTER_COUNT} registers. */
  private static final double ALPHA = 0.7213 / (1 + 1.079 / REGISTER_COUNT);

  private static final long FNV_OFFSET = 0xcbf29ce484222325L;

  private static final long FNV_PRIME = 0x100000001b3L;

  private final byte[] registers;

  ClientSketch() {
    this.registers = new byte[REGISTER_COUNT];
  }

  private ClientSketch(byte[] registers) {
    this.registers = registers;
  }

  /**
   * Adds a client known by two values, such as its address and its User Agent; the same as adding
   * the first, a line feed and the second.
   *
   * @param first  The first value.
   * @param second The second value, or {@code null} for the first alone.
   */
  void add(String first, @Nullable String second) {
    long h = fnv(FNV_OFFSET, first);
    if (second != null) h = fnv(fnv1a(h, '\n'), second);
    addHash(fmix64(h));
  }

  /** Adds a client known by one value. */
  void add(String key) {
    addHash(fmix64(fnv(FNV_OFFSET, key)));
  }

  /** Adds a hash, for tests of the estimate. */
  void addHash(long hash) {
    int index = (int) (hash >>> (64 - PRECISION));
    long rest = hash << PRECISION;
    // The position of the first 1 bit of the remaining bits, from 1; one more when they are all 0
    int rank = rest == 0 ? 64 - PRECISION + 1 : Long.numberOfLeadingZeros(rest) + 1;
    if (rank > this.registers[index]) this.registers[index] = (byte) rank;
  }

  /** Keeps the largest value of each register of the two sketches. */
  void merge(ClientSketch other) {
    for (int i = 0; i < REGISTER_COUNT; i++) {
      if (other.registers[i] > this.registers[i]) this.registers[i] = other.registers[i];
    }
  }

  /** @return the estimated number of distinct clients added. */
  long estimate() {
    return estimate(this.registers);
  }

  /**
   * @param registers {@value #REGISTER_COUNT} registers.
   * @return the estimated number of distinct clients.
   */
  static long estimate(byte[] registers) {
    double sum = 0;
    int zeros = 0;
    for (byte register : registers) {
      sum += Math.scalb(1.0, -register);
      if (register == 0) zeros++;
    }
    double estimate = ALPHA * REGISTER_COUNT * REGISTER_COUNT / sum;
    // Linear counting while registers are empty: much more accurate for small numbers
    if (estimate <= 2.5 * REGISTER_COUNT && zeros > 0) estimate = REGISTER_COUNT * Math.log((double) REGISTER_COUNT / zeros);
    return Math.round(estimate);
  }

  /** @return whether no client was added. */
  boolean isEmpty() {
    for (byte register : this.registers) {
      if (register != 0) return false;
    }
    return true;
  }

  /** @return a copy of the registers. */
  byte[] registers() {
    return this.registers.clone();
  }

  /** @return the registers in Base64. */
  String toBase64() {
    return Base64.getEncoder().encodeToString(this.registers);
  }

  /**
   * @param base64 The registers of a sketch, from {@link #toBase64()}.
   * @return the sketch.
   * @throws IllegalArgumentException if it is not {@value #REGISTER_COUNT} bytes in Base64.
   */
  static ClientSketch fromBase64(String base64) {
    byte[] registers = Base64.getDecoder().decode(base64);
    if (registers.length != REGISTER_COUNT) throw new IllegalArgumentException("Not " + REGISTER_COUNT + " registers: " + registers.length);
    return new ClientSketch(registers);
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof ClientSketch && Arrays.equals(this.registers, ((ClientSketch) o).registers);
  }

  @Override
  public int hashCode() {
    return Arrays.hashCode(this.registers);
  }

  /** @return the hash of a key, as {@link #add(String)} uses it. */
  static long hash(String key) {
    return fmix64(fnv(FNV_OFFSET, key));
  }

  private static long fnv(long h, String value) {
    long hash = h;
    for (int i = 0; i < value.length(); i++) hash = fnv1a(hash, value.charAt(i));
    return hash;
  }

  private static long fnv1a(long h, char c) {
    return (h ^ c) * FNV_PRIME;
  }

  /** The finalizer of MurmurHash3. */
  private static long fmix64(long h) {
    long k = h;
    k ^= k >>> 33;
    k *= 0xff51afd7ed558ccdL;
    k ^= k >>> 33;
    k *= 0xc4ceb9fe1a85ec53L;
    k ^= k >>> 33;
    return k;
  }

}
