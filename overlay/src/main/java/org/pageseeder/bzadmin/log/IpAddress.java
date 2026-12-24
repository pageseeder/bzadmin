package org.pageseeder.bzadmin.log;

import java.util.Arrays;

import org.jspecify.annotations.Nullable;

/**
 * An IPv4 or IPv6 address read from text, without name resolution: {@code InetAddress} would look up
 * a name that is not a literal address, and a request log may hold names.
 *
 * <p>An IPv4-mapped IPv6 address ({@code ::ffff:192.0.2.1}) is the IPv4 address, so that a client
 * logged either way is counted and filtered as one.
 *
 * <p>Public for {@code ClientForwarding}, which tells internal addresses apart; not an API of the overlay.
 */
public final class IpAddress {

  /** The prefix of the ranges of IPv4 addresses counted together. */
  static final int IPV4_RANGE = 24;

  /** The prefix of the ranges of IPv6 addresses counted together. */
  static final int IPV6_RANGE = 48;

  /** 4 bytes for IPv4, 16 for IPv6. */
  private final byte[] bytes;

  private IpAddress(byte[] bytes) {
    this.bytes = bytes;
  }

  /**
   * @param text An IPv4 address in dotted decimal, or an IPv6 address, optionally in brackets.
   * @return the address, or {@code null} if the text is not one.
   */
  public static @Nullable IpAddress parse(String text) {
    String s = text;
    if (s.length() > 2 && s.charAt(0) == '[' && s.charAt(s.length() - 1) == ']') s = s.substring(1, s.length() - 1);
    if (s.isEmpty() || s.length() > 45) return null;
    byte[] bytes = s.indexOf(':') >= 0 ? ipv6(s) : ipv4(s);
    if (bytes == null) return null;
    if (bytes.length == 16 && isMapped(bytes)) bytes = Arrays.copyOfRange(bytes, 12, 16);
    return new IpAddress(bytes);
  }

  /**
   * @return whether this is an IPv4 address.
   */
  boolean isIpv4() {
    return this.bytes.length == 4;
  }

  /**
   * @return the number of bits of the address: 32 or 128.
   */
  int bits() {
    return this.bytes.length * 8;
  }

  /**
   * The scope of an address: where it can come from.
   */
  public enum Scope {

    /** This machine: {@code 127.0.0.0/8}, {@code ::1}. */
    LOOPBACK("loopback"),

    /** A private network: {@code 10.0.0.0/8}, {@code 172.16.0.0/12}, {@code 192.168.0.0/16}, {@code fc00::/7}. */
    PRIVATE("private"),

    /** A link without addressing: {@code 169.254.0.0/16}, {@code fe80::/10}. */
    LINK_LOCAL("link-local"),

    /** The shared space of carrier-grade NAT and overlay networks: {@code 100.64.0.0/10}. */
    SHARED("shared"),

    /** Any other address. */
    PUBLIC("public");

    /** The name in the output. */
    public final String id;

    Scope(String id) {
      this.id = id;
    }
  }

  /**
   * @return the scope of this address.
   */
  public Scope scope() {
    int a = this.bytes[0] & 0xFF;
    int b = this.bytes[1] & 0xFF;
    return isIpv4() ? ipv4Scope(a, b) : ipv6Scope(a, b);
  }

  /**
   * @return the scope of an IPv4 address from its first two bytes.
   */
  private static Scope ipv4Scope(int a, int b) {
    if (a == 127) return Scope.LOOPBACK;
    if (a == 10 || a == 172 && (b & 0xF0) == 16 || a == 192 && b == 168) return Scope.PRIVATE;
    if (a == 169 && b == 254) return Scope.LINK_LOCAL;
    if (a == 100 && (b & 0xC0) == 64) return Scope.SHARED;
    return Scope.PUBLIC;
  }

  /**
   * @return the scope of this IPv6 address, given its first two bytes.
   */
  private Scope ipv6Scope(int a, int b) {
    if ((a & 0xFE) == 0xFC) return Scope.PRIVATE;
    if (a == 0xFE && (b & 0xC0) == 0x80) return Scope.LINK_LOCAL;
    for (int i = 0; i < 15; i++) {
      if (this.bytes[i] != 0) return Scope.PUBLIC;
    }
    return this.bytes[15] == 1 ? Scope.LOOPBACK : Scope.PUBLIC;
  }

  /**
   * @param cidr A range as {@link #range()} writes it, such as {@code 10.0.0.0/24} or {@code fe80::/48}.
   * @return the scope of the addresses in the range, or {@code null} if it is not one. The ranges
   *   counted are within one scope, except {@code ::/48}, which has {@code ::1}, the only address of it
   *   that a client connects from: loopback.
   */
  static @Nullable Scope rangeScope(String cidr) {
    int slash = cidr.indexOf('/');
    IpAddress network = parse(slash < 0 ? cidr : cidr.substring(0, slash));
    if (network == null) return null;
    if (!network.isIpv4() && Arrays.equals(network.bytes, new byte[16])) return Scope.LOOPBACK;
    return network.scope();
  }

  /**
   * @return whether this is a loopback, private or link-local address, as a proxy on the same machine
   *   or network connects from: any scope but {@link Scope#PUBLIC}.
   */
  public boolean isInternal() {
    return scope() != Scope.PUBLIC;
  }

  /**
   * @return whether the first bits of the two addresses are the same; never for addresses of different kinds.
   */
  boolean samePrefix(IpAddress other, int prefix) {
    if (other.bytes.length != this.bytes.length) return false;
    int full = prefix / 8;
    for (int i = 0; i < full; i++) {
      if (this.bytes[i] != other.bytes[i]) return false;
    }
    int rest = prefix % 8;
    if (rest == 0) return true;
    int mask = (0xFF << (8 - rest)) & 0xFF;
    return (this.bytes[full] & mask) == (other.bytes[full] & mask);
  }

  /**
   * @return the range that this address is counted in, in CIDR notation: {@code 192.0.2.0/24} or
   *   {@code 2001:db8::/48}.
   */
  String range() {
    if (isIpv4()) {
      return (this.bytes[0] & 0xFF) + "." + (this.bytes[1] & 0xFF) + "." + (this.bytes[2] & 0xFF) + ".0/" + IPV4_RANGE;
    }
    // The first three groups, without the zero groups that end them, which '::' replaces
    int[] groups = new int[3];
    for (int i = 0; i < 3; i++) groups[i] = (this.bytes[2 * i] & 0xFF) << 8 | (this.bytes[2 * i + 1] & 0xFF);
    int last = 2;
    while (last >= 0 && groups[last] == 0) last--;
    StringBuilder range = new StringBuilder();
    for (int i = 0; i <= last; i++) {
      if (i > 0) range.append(':');
      range.append(Integer.toHexString(groups[i]));
    }
    return range.append("::/").append(IPV6_RANGE).toString();
  }

  @Override
  public boolean equals(@Nullable Object o) {
    return o instanceof IpAddress && Arrays.equals(this.bytes, ((IpAddress) o).bytes);
  }

  @Override
  public int hashCode() {
    return Arrays.hashCode(this.bytes);
  }

  private static boolean isMapped(byte[] bytes) {
    for (int i = 0; i < 10; i++) {
      if (bytes[i] != 0) return false;
    }
    return bytes[10] == (byte) 0xFF && bytes[11] == (byte) 0xFF;
  }

  /**
   * @return the 4 bytes of a dotted decimal address, or {@code null}.
   */
  private static byte @Nullable [] ipv4(String s) {
    byte[] bytes = new byte[4];
    int start = 0;
    for (int part = 0; part < 4; part++) {
      int end = s.indexOf('.', start);
      if (end < 0) end = s.length();
      int value = octet(s, start, end);
      if (value < 0) return null;
      bytes[part] = (byte) value;
      start = end + 1;
    }
    return start == s.length() + 1 ? bytes : null;
  }

  /**
   * @return the decimal value from 0 to 255 between the two indexes, or -1.
   */
  private static int octet(String s, int start, int end) {
    if (end <= start) return -1;
    int value = 0;
    for (int i = start; i < end; i++) {
      char c = s.charAt(i);
      if (c < '0' || c > '9') return -1;
      value = value * 10 + (c - '0');
      if (value > 255) return -1;
    }
    return value;
  }

  /**
   * @return the 16 bytes of an IPv6 address (RFC 4291, 2.2), or {@code null}.
   */
  private static byte @Nullable [] ipv6(String s) {
    int gap = s.indexOf("::");
    if (gap >= 0 && s.indexOf("::", gap + 1) >= 0) return null;
    int[] head = gap < 0 ? groups(s) : optionalGroups(s.substring(0, gap));
    int[] tail = gap < 0 ? new int[0] : optionalGroups(s.substring(gap + 2));
    if (head == null || tail == null) return null;
    int count = head.length + tail.length;
    if (gap < 0 ? count != 8 : count > 7) return null;
    int[] all = new int[8];
    System.arraycopy(head, 0, all, 0, head.length);
    System.arraycopy(tail, 0, all, 8 - tail.length, tail.length);
    byte[] bytes = new byte[16];
    for (int i = 0; i < 8; i++) {
      bytes[2 * i] = (byte) (all[i] >> 8);
      bytes[2 * i + 1] = (byte) all[i];
    }
    return bytes;
  }

  /**
   * @return the groups of a possibly empty side of {@code ::}, or {@code null}.
   */
  private static int @Nullable [] optionalGroups(String s) {
    return s.isEmpty() ? new int[0] : groups(s);
  }

  /**
   * @return the 16-bit groups separated by colons, the last of which may be an IPv4 address (two
   *   groups), or {@code null}.
   */
  private static int @Nullable [] groups(String s) {
    String[] parts = s.split(":", -1);
    int last = parts.length - 1;
    boolean dotted = parts[last].indexOf('.') >= 0;
    int[] groups = new int[parts.length + (dotted ? 1 : 0)];
    for (int i = 0; i < last; i++) {
      groups[i] = hexGroup(parts[i]);
      if (groups[i] < 0) return null;
    }
    if (dotted) {
      byte[] ipv4 = ipv4(parts[last]);
      if (ipv4 == null) return null;
      groups[last] = (ipv4[0] & 0xFF) << 8 | (ipv4[1] & 0xFF);
      groups[last + 1] = (ipv4[2] & 0xFF) << 8 | (ipv4[3] & 0xFF);
    } else {
      groups[last] = hexGroup(parts[last]);
      if (groups[last] < 0) return null;
    }
    return groups;
  }

  /**
   * @return the value of one to four hexadecimal digits, or -1.
   */
  private static int hexGroup(String part) {
    if (part.isEmpty() || part.length() > 4) return -1;
    int value = 0;
    for (int i = 0; i < part.length(); i++) {
      int digit = hexDigit(part.charAt(i));
      if (digit < 0) return -1;
      value = value << 4 | digit;
    }
    return value;
  }

  /**
   * @return the value of an ASCII hexadecimal digit, or -1: Character.digit also accepts other
   *   scripts' digits.
   */
  private static int hexDigit(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    return -1;
  }

}
