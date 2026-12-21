package org.pageseeder.bzadmin.log;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * The limit of the analysis of a request log, from the value of its global property in MiB.
 */
final class AnalysisLimitTest {

  @ParameterizedTest
  @CsvSource({
      // Not set, or not a number: the default
      ",128", "' ',128", "many,128", "1.5,128", "512MB,128",
      "1,1", "' 512 ',512", "1024,1024",
      // Within the limits
      "0,1", "-5,1", "-99999999999999999999,1", "1025,1024", "99999999999999999999,1024"
  })
  void readsTheLimit(String value, long mebibytes) {
    assertEquals(mebibytes * 1024 * 1024, AnalysisLimit.bytes(value));
  }

}
