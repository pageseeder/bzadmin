package org.pageseeder.bzadmin.log;

/**
 * Receives the lines of a request log read by {@link RequestScan}.
 */
interface RequestSink {

  /**
   * Counts a line of the file.
   *
   * @param line The line, without its line feed.
   * @param cut  Whether the line was cut at its maximum length: it is not recognized.
   * @param n    The number of the line in the file (from 1), or 0 when unknown.
   */
  void add(String line, boolean cut, long n);

}
