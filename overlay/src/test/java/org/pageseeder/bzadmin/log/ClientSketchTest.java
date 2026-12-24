package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;

import org.junit.jupiter.api.Test;

/**
 * The estimate of distinct clients: its error against exact counts, the union of sketches and their
 * format.
 */
final class ClientSketchTest {

  @Test
  void estimatesNothingWhenEmpty() {
    ClientSketch sketch = new ClientSketch();
    assertTrue(sketch.isEmpty());
    assertEquals(0, sketch.estimate());
  }

  @Test
  void countsEachClientOnce() {
    ClientSketch sketch = new ClientSketch();
    for (int i = 0; i < 1000; i++) sketch.add("192.0.2.1", "Mozilla/5.0");
    assertEquals(1, sketch.estimate());
  }

  /** Linear counting while few registers are used: within 2, or three standard errors (about 7%). */
  @Test
  void countsSmallNumbersClosely() {
    ClientSketch sketch = new ClientSketch();
    for (int n = 1; n <= 200; n++) {
      sketch.add(address(n), "Mozilla/5.0");
      long estimate = sketch.estimate();
      assertTrue(Math.abs(estimate - n) <= Math.max(2, n * 0.07), n + " clients: " + estimate);
    }
  }

  /** About 3% whatever the number of clients; never far beyond three times that. */
  @Test
  void estimatesWithinItsError() {
    ClientSketch sketch = new ClientSketch();
    double total = 0;
    int checks = 0;
    double worst = 0;
    for (int n = 1; n <= 100_000; n++) {
      sketch.add(address(n), "Mozilla/5.0 (Macintosh) Safari/" + (n % 7));
      if (n >= 500 && n % 500 == 0) {
        double error = Math.abs(sketch.estimate() - n) / (double) n;
        total += error;
        worst = Math.max(worst, error);
        checks++;
      }
    }
    assertTrue(total / checks < 0.04, "Average error " + total / checks);
    assertTrue(worst < 0.10, "Largest error " + worst);
  }

  @Test
  void countsAClientInSeveralSketchesOnceInTheirUnion() {
    ClientSketch first = new ClientSketch();
    ClientSketch second = new ClientSketch();
    ClientSketch all = new ClientSketch();
    for (int n = 0; n < 6000; n++) {
      if (n < 4000) first.add(address(n), "a");
      if (n >= 2000) second.add(address(n), "a");
      all.add(address(n), "a");
    }
    first.merge(second);
    assertEquals(all, first, "The same registers as a sketch of all the clients");
    assertTrue(Math.abs(first.estimate() - 6000) < 6000 * 0.1, Long.toString(first.estimate()));
  }

  @Test
  void hashesTwoValuesAsTheFirstALineFeedAndTheSecond() {
    ClientSketch pair = new ClientSketch();
    pair.add("192.0.2.1", "curl/8");
    ClientSketch joined = new ClientSketch();
    joined.add("192.0.2.1\ncurl/8");
    assertEquals(joined, pair);
    ClientSketch alone = new ClientSketch();
    alone.add("192.0.2.1", null);
    assertNotEquals(pair, alone, "An address without a User Agent is another client");
  }

  /** The hash is part of the format: the same key always goes to the same register. */
  @Test
  void hashesWithFnv1aAndFmix64() {
    // fmix64 of the FNV-1a offset basis, and of FNV-1a("a") = 0xaf63dc4c8601ec8c, a published test vector
    assertEquals(0xefd01f60ba992926L, ClientSketch.hash(""));
    assertEquals(0x82a2a958a9bece5bL, ClientSketch.hash("a"));
    assertEquals(ClientSketch.hash("192.0.2.1"), ClientSketch.hash("192.0.2.1"));
    assertNotEquals(ClientSketch.hash("192.0.2.1"), ClientSketch.hash("192.0.2.2"));
  }

  @Test
  void writesItsRegistersInBase64() {
    ClientSketch sketch = new ClientSketch();
    for (int n = 0; n < 100; n++) sketch.add(address(n));
    String base64 = sketch.toBase64();
    assertEquals(ClientSketch.REGISTER_COUNT, Base64.getDecoder().decode(base64).length);
    assertEquals(sketch, ClientSketch.fromBase64(base64));
    assertThrows(IllegalArgumentException.class, () -> ClientSketch.fromBase64("AAAA"));
  }

  @Test
  void ranksTheRemainingBitsOfTheHash() {
    ClientSketch sketch = new ClientSketch();
    // Register 0, and a first 1 bit right after the bits of the register
    sketch.addHash(1L << (63 - ClientSketch.PRECISION));
    assertEquals(1, sketch.registers()[0]);
    // Register 1023, every remaining bit 0: the largest rank
    sketch.addHash(-1L << (64 - ClientSketch.PRECISION));
    assertEquals(64 - ClientSketch.PRECISION + 1, sketch.registers()[ClientSketch.REGISTER_COUNT - 1]);
  }

  private static String address(int n) {
    return "10." + (n >>> 16 & 0xff) + '.' + (n >>> 8 & 0xff) + '.' + (n & 0xff);
  }

}
