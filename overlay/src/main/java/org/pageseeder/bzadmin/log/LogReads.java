package org.pageseeder.bzadmin.log;

import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * Limits the number of log files read at the same time: each read is bounded, and this bounds the
 * reads together (memory and I/O), whatever the number of requests. Analyses read much more than the
 * reads of lines, so they can only take some of the reads: the others are always left for lines.
 */
final class LogReads {

  /** The maximum number of reads at the same time. */
  static final int MAX_CONCURRENT = 4;

  /** The maximum number of analyses at the same time, among these reads. */
  static final int MAX_ANALYSES = 2;

  /** How long a read waits for another one to finish before it is refused. */
  static final long WAIT_MILLIS = 2000;

  private static final Semaphore PERMITS = new Semaphore(MAX_CONCURRENT, true);

  private static final Semaphore ANALYSES = new Semaphore(MAX_ANALYSES, true);

  private LogReads() {
  }

  /**
   * @return whether the read can start; if so, it must {@link #release()} when it is done.
   */
  static boolean acquire() {
    return acquire(PERMITS, TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS));
  }

  static void release() {
    PERMITS.release();
  }

  /**
   * @return whether the analysis can start, within the wait of a read; if so, it must
   *   {@link #releaseAnalysis()} when it is done.
   */
  static boolean acquireAnalysis() {
    long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(WAIT_MILLIS);
    if (!acquire(ANALYSES, deadline - System.nanoTime())) return false;
    if (acquire(PERMITS, deadline - System.nanoTime())) return true;
    ANALYSES.release();
    return false;
  }

  static void releaseAnalysis() {
    PERMITS.release();
    ANALYSES.release();
  }

  private static boolean acquire(Semaphore permits, long nanos) {
    try {
      return permits.tryAcquire(nanos, TimeUnit.NANOSECONDS);
    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

}
