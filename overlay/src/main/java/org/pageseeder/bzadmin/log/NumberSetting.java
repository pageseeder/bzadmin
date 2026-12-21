package org.pageseeder.bzadmin.log;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A global property whose value is a whole number within fixed limits: a number out of range is
 * brought within it, and any other value is the default. Each such value is reported once.
 */
final class NumberSetting {

  private static final Logger LOGGER = LoggerFactory.getLogger(NumberSetting.class);

  private final String property;

  /** What the number is, for the warnings: {@code The number of recent log events held}. */
  private final String description;

  private final int max;

  private final int defaultValue;

  /** The invalid values already reported. */
  private final Set<String> reported = ConcurrentHashMap.newKeySet();

  /**
   * @param property     The name of the global property.
   * @param description  What the number is, starting a sentence.
   * @param max          The largest value; the smallest is 1.
   * @param defaultValue The value when the property is not set or is not a number.
   */
  NumberSetting(String property, String description, int max, int defaultValue) {
    this.property = property;
    this.description = description;
    this.max = max;
    this.defaultValue = defaultValue;
  }

  /**
   * @param value The value of the global property (may be {@code null}).
   * @return the number to use, from 1 to the largest value.
   */
  int parse(@Nullable String value) {
    if (value == null || value.isBlank()) return this.defaultValue;
    String text = value.strip();
    if (!text.matches("[+-]?\\d+")) {
      report(value, "is not a number, using " + this.defaultValue);
      return this.defaultValue;
    }
    long number;
    try {
      number = Long.parseLong(text);
    } catch (NumberFormatException ex) {
      // Too many digits: still out of range
      number = text.startsWith("-") ? Long.MIN_VALUE : Long.MAX_VALUE;
    }
    if (number < 1) {
      report(value, "is less than 1, using 1");
      return 1;
    }
    if (number > this.max) {
      report(value, "is more than " + this.max + ", using " + this.max);
      return this.max;
    }
    return (int) number;
  }

  private void report(String value, String problem) {
    if (this.reported.add(value)) LOGGER.warn("{} ({}={}) {}", this.description, this.property, value, problem);
  }

}
