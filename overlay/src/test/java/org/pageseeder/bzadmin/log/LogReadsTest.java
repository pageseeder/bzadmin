package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Analyses never take all the reads of log files, and a refused one keeps no permit.
 */
final class LogReadsTest {

  private static final int LINE_READS = LogReads.MAX_CONCURRENT - LogReads.MAX_ANALYSES;

  @Test
  void leavesReadsForLines() {
    int analyses = 0;
    int reads = 0;
    try {
      while (analyses < LogReads.MAX_ANALYSES && LogReads.acquireAnalysis()) analyses++;
      assertEquals(LogReads.MAX_ANALYSES, analyses);
      assertFalse(LogReads.acquireAnalysis(), "One analysis too many");
      while (reads < LINE_READS && LogReads.acquire()) reads++;
      assertEquals(LINE_READS, reads, "The refused analysis holds no read");
    } finally {
      for (int i = 0; i < reads; i++) LogReads.release();
      for (int i = 0; i < analyses; i++) LogReads.releaseAnalysis();
    }
    assertAllFree();
  }

  @Test
  void releasesTheAnalysisWhenNoReadIsFree() {
    int reads = 0;
    try {
      while (reads < LogReads.MAX_CONCURRENT && LogReads.acquire()) reads++;
      assertEquals(LogReads.MAX_CONCURRENT, reads);
      assertFalse(LogReads.acquireAnalysis(), "Every read is taken");
    } finally {
      for (int i = 0; i < reads; i++) LogReads.release();
    }
    assertAllFree();
  }

  @Test
  void keepsNothingWhenInterrupted() {
    Thread.currentThread().interrupt();
    assertFalse(LogReads.acquireAnalysis());
    assertTrue(Thread.interrupted(), "Still interrupted; cleared for the next test");
    assertAllFree();
  }

  /** Takes every permit of both kinds, then releases them. */
  private static void assertAllFree() {
    int analyses = 0;
    int reads = 0;
    try {
      while (analyses < LogReads.MAX_ANALYSES && LogReads.acquireAnalysis()) analyses++;
      while (reads < LINE_READS && LogReads.acquire()) reads++;
      assertEquals(LogReads.MAX_ANALYSES, analyses);
      assertEquals(LINE_READS, reads);
    } finally {
      for (int i = 0; i < reads; i++) LogReads.release();
      for (int i = 0; i < analyses; i++) LogReads.releaseAnalysis();
    }
  }

}
