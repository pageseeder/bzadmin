package org.pageseeder.bzadmin.log;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.GlobalSettings;

/**
 * The most bytes that the analysis of a request log reads: of text, and for an archive of
 * compressed data too, since an archive can be long without giving any text.
 *
 * <p>The host sets it with the global property {@value #PROPERTY}, in MiB. It bounds the time and
 * the I/O of an analysis; its memory is bounded by {@link RequestStats}, whatever the limit.
 */
final class AnalysisLimit {

  /** The global property of the limit, in MiB. */
  static final String PROPERTY = "berlioz.admin.logs.analysis-limit";

  /** The limit when the property is not set, in MiB. */
  static final int DEFAULT_MIB = 128;

  /** The largest limit, in MiB. */
  static final int MAX_MIB = 1024;

  private static final long MIB = 1024L * 1024;

  /** The largest limit, in bytes. */
  static final long MAX_BYTES = MAX_MIB * MIB;

  private static final NumberSetting SETTING =
      new NumberSetting(PROPERTY, "The limit of the analysis of a request log in MiB", MAX_MIB, DEFAULT_MIB);

  private AnalysisLimit() {
  }

  /**
   * @return the limit as configured now, in bytes.
   */
  static long bytes() {
    return bytes(GlobalSettings.get(PROPERTY));
  }

  /**
   * @param value The value of the global property (may be {@code null}).
   * @return the limit, in bytes.
   */
  static long bytes(@Nullable String value) {
    return SETTING.parse(value) * MIB;
  }

}
