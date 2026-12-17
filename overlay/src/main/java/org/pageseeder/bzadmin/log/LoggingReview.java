package org.pageseeder.bzadmin.log;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.pageseeder.bzadmin.log.LoggingConfiguration.Retention;

/**
 * What the Security view checks of the logging framework ({@code docs/design/security.md}): what
 * limits the files of its appenders, whether they are in the web application, whether the audit log
 * is written, and the level of the root logger. It has counts and the levels of the root and audit loggers, no path and no name.
 *
 * <p>Every file appender counts, started or not: one that stopped because the disk is full still
 * has no limit.
 *
 * @author Christophe Lauret
 * @version 0.14.3
 * @since 0.14.3
 */
public final class LoggingReview {

  private final LoggingConfiguration configuration;

  private final EventLevel rootLevel;

  private final EventLevel auditLevel;

  private final boolean auditOutput;

  private LoggingReview(LoggingConfiguration configuration, EventLevel rootLevel, EventLevel auditLevel, boolean auditOutput) {
    this.configuration = configuration;
    this.rootLevel = rootLevel;
    this.auditLevel = auditLevel;
    this.auditOutput = auditOutput;
  }

  /**
   * @return the review of the logging framework as it is now, or {@code null} when it cannot be inspected.
   */
  public static @Nullable LoggingReview current() {
    return of(GetLoggingConfiguration.configuration(LoggingBackends.current()));
  }

  static @Nullable LoggingReview of(LoggingConfiguration configuration) {
    LoggingConfiguration.Logger audit = configuration.audit;
    if (!configuration.inspected() || audit == null || audit.effectiveLevel == null) return null;
    // The root logger is always listed, first
    EventLevel root = configuration.loggers.get(0).effectiveLevel;
    if (root == null) return null;
    return new LoggingReview(configuration, root, audit.effectiveLevel, audit.output);
  }

  /**
   * @return the number of appenders with a file that is never rolled.
   */
  public int neverRolled() {
    return count(Retention.NEVER_ROLLED);
  }

  /**
   * @return the number of appenders that roll files but never delete the archives.
   */
  public int neverDeleted() {
    return count(Retention.NEVER_DELETED);
  }

  /**
   * @return the number of appenders that delete archives after a number of periods.
   */
  public int timeLimited() {
    return count(Retention.TIME_LIMITED);
  }

  /**
   * @return the number of appenders that limit the size and the number of files.
   */
  public int sizeLimited() {
    return count(Retention.SIZE_LIMITED);
  }

  /**
   * @return the number of appenders whose limits are unknown; those past the limit of the inspection count as one.
   */
  public int unknown() {
    return count(Retention.UNKNOWN) + (this.configuration.moreAppenders ? 1 : 0);
  }

  /**
   * @param root The root directory of the web application.
   * @return the number of appenders with a file, or archives, that the container could serve: in the
   *   web application, outside {@code WEB-INF} and {@code META-INF}.
   */
  public int exposed(Path root) {
    int exposed = 0;
    for (LoggingConfiguration.Appender a : this.configuration.appenders) {
      if (isServed(root, a.file, true) || isServed(root, a.archives, false)) exposed++;
    }
    return exposed;
  }

  /**
   * @return the level of the root logger.
   */
  public EventLevel rootLevel() {
    return this.rootLevel;
  }

  /**
   * @return the effective level of the audit logger.
   */
  public EventLevel auditLevel() {
    return this.auditLevel;
  }

  /**
   * @return whether an appender that writes receives the events of the audit logger.
   */
  public boolean auditOutput() {
    return this.auditOutput;
  }

  private int count(Retention retention) {
    int count = 0;
    for (LoggingConfiguration.Appender a : this.configuration.appenders) {
      if (a.retention == retention) count++;
    }
    return count;
  }

  /**
   * @param path   The path of a file, or of a directory.
   * @param isFile Whether it is a file: only its directory matters.
   */
  private static boolean isServed(Path root, @Nullable String path, boolean isFile) {
    if (path == null) return false;
    try {
      Path directory = Path.of(path).toAbsolutePath().normalize();
      if (isFile) directory = directory.getParent();
      if (directory == null) return false;
      // As configured, and with links resolved: either can be in the web application
      return isServed(root.toAbsolutePath().normalize(), directory) || isServed(real(root), real(directory));
    } catch (InvalidPathException ex) {
      return false;
    }
  }

  private static boolean isServed(Path root, Path directory) {
    if (!directory.startsWith(root)) return false;
    if (directory.equals(root)) return true;
    String first = directory.getName(root.getNameCount()).toString();
    return !"WEB-INF".equalsIgnoreCase(first) && !"META-INF".equalsIgnoreCase(first);
  }

  /**
   * @return the path with its links resolved, or as it is when it does not exist.
   */
  private static Path real(Path path) {
    try {
      return path.toRealPath();
    } catch (IOException ex) {
      return path.toAbsolutePath().normalize();
    }
  }

}
