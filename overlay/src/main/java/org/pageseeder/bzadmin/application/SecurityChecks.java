package org.pageseeder.bzadmin.application;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.pageseeder.bzadmin.log.EventLevel;

/**
 * The rules of the Security view: the result of each check from its facts and the environment hint
 * ({@code docs/design/security.md}). No setting is read here.
 *
 * @author Christophe Lauret
 * @version 0.14.3
 * @since 0.14.2
 */
final class SecurityChecks {

  /** The global property with the environment hint of the Security view. */
  static final String ENVIRONMENT_PROPERTY = "berlioz.admin.environment";

  /** The source of a hint set to a valid value. */
  private static final String SOURCE_CONFIGURED = "configured";

  /** The source of a hint set to an invalid value. */
  private static final String SOURCE_INVALID = "invalid";

  /** The fact with the value of a setting. */
  private static final String FACT_VALUE = "value";

  /** The fact with whether a setting is configured. */
  private static final String FACT_CONFIGURED = "configured";

  /** The fact with the servlet a check is about. */
  private static final String FACT_SERVLET = "servlet";

  /** The fact with the servlet container the application runs in. */
  private static final String FACT_CONTAINER = "container";

  private SecurityChecks() {
  }

  /** The result of a check. */
  enum Result {

    /** A setting the application can observe that should change, for the environment shown. */
    ATTENTION,

    /** A fact, without judgement or as expected for the environment shown. */
    OBSERVED,

    /** Something the application cannot establish: the host must check it. */
    VERIFY;

    String value() {
      return name().toLowerCase(Locale.ROOT);
    }

  }

  /** The environment hint. */
  enum Environment {

    /** Not set, or not a valid value: facts only, no environment-specific attention. */
    UNSET,

    /** Diagnostic and local settings are expected. */
    DEVELOPMENT,

    /** Diagnostic and local settings need attention. */
    PRODUCTION;

    String value() {
      return name().toLowerCase(Locale.ROOT);
    }

    /**
     * @param production The result in production.
     * @return the result of a setting acceptable in development only.
     */
    Result developmentOnly(Result production) {
      switch (this) {
        case DEVELOPMENT: return Result.OBSERVED;
        case PRODUCTION: return production;
        default: return Result.VERIFY;
      }
    }

  }

  /** The category of a check: the group of the view that shows it. */
  enum Category {

    /** Access to the admin pages: the environment hint, the access ceiling, the mappings, the login. */
    ADMIN,

    /** Berlioz's own settings. */
    BERLIOZ,

    /** The log files, audit log and level of the logging framework, and the container's request log. */
    LOGGING,

    /** Sessions and their cookie. */
    SESSION,

    /** The servlet container. */
    CONTAINER,

    /** The network in front of the application. */
    TRANSPORT;

    String value() {
      return name().toLowerCase(Locale.ROOT);
    }

  }

  /** A check: its stable id, its category, its result and its facts, in order. */
  static final class Check {

    final String id;

    final Category category;

    final Result result;

    /** String, Boolean, Integer or a list of strings. */
    final Map<String, Object> facts = new LinkedHashMap<>();

    Check(String id, Category category, Result result) {
      this.id = id;
      this.category = category;
      this.result = result;
    }

    Check fact(String name, @Nullable Object value) {
      if (value != null) this.facts.put(name, value);
      return this;
    }

  }

  /** Where the environment hint comes from. */
  static final class Hint {

    final Environment environment;

    /** {@code default}, {@code configured} or {@code invalid}. */
    final String source;

    Hint(Environment environment, String source) {
      this.environment = environment;
      this.source = source;
    }

  }

  /**
   * @param value The value of {@value #ENVIRONMENT_PROPERTY}, {@code null} when not set.
   * @return the hint: an invalid value is {@link Environment#UNSET}.
   */
  static Hint hint(@Nullable String value) {
    if (value == null) return new Hint(Environment.UNSET, "default");
    switch (value.trim().toLowerCase(Locale.ROOT)) {
      case "development": return new Hint(Environment.DEVELOPMENT, SOURCE_CONFIGURED);
      case "production": return new Hint(Environment.PRODUCTION, SOURCE_CONFIGURED);
      default: return new Hint(Environment.UNSET, SOURCE_INVALID);
    }
  }

  static Check environment(Hint hint) {
    Result result = SOURCE_INVALID.equals(hint.source) ? Result.ATTENTION : Result.OBSERVED;
    Check check = new Check("environment", Category.ADMIN, result);
    if (hint.environment != Environment.UNSET) check.fact(FACT_VALUE, hint.environment.value());
    return check.fact("source", hint.source);
  }

  static Check accessCeiling(String ceiling, String source) {
    return new Check("access-ceiling", Category.ADMIN, Result.OBSERVED).fact("ceiling", ceiling).fact("source", source);
  }

  /**
   * @param berlioz         How Berlioz is mapped: {@code extension}, {@code prefix} or {@code none}.
   * @param servletProblems Whether the servlet mappings prevent the admin pages from running.
   */
  static Check berliozMapping(String berlioz, boolean servletProblems) {
    Check check = new Check("berlioz-mapping", Category.ADMIN, servletProblems ? Result.ATTENTION : Result.OBSERVED)
        .fact(FACT_VALUE, berlioz);
    if (servletProblems) check.fact("servlet-problem", true);
    return check;
  }

  static Check adminFilter(boolean declared) {
    return new Check("admin-filter", Category.ADMIN, declared ? Result.OBSERVED : Result.ATTENTION).fact("declared", declared);
  }

  /**
   * @param uncovered     The admin roots that the filter does not cover.
   * @param byServletName Whether the filter is mapped to servlets by name.
   * @return the coverage of a declared filter.
   */
  static Check adminFilterCoverage(Collection<String> uncovered, boolean byServletName) {
    boolean problem = !byServletName && !uncovered.isEmpty();
    Check check = new Check("admin-filter-coverage", Category.ADMIN, problem ? Result.ATTENTION : Result.OBSERVED);
    if (problem) check.fact("uncovered", List.copyOf(uncovered));
    if (byServletName) check.fact("by-servlet-name", true);
    return check;
  }

  /**
   * @return always verify: the dispatcher types and the order after the host's authentication cannot
   *   be read through the Servlet API.
   */
  static Check adminFilterOrder() {
    return new Check("admin-filter-order", Category.ADMIN, Result.VERIFY);
  }

  /**
   * @param status The status of the fallback login password, as {@code GetAdminLogin}.
   */
  static Check fallbackLogin(String status, Environment env) {
    Result result;
    if ("incomplete".equals(status) || SOURCE_INVALID.equals(status)) result = Result.ATTENTION;
    else if ("plain".equals(status)) result = env.developmentOnly(Result.ATTENTION);
    else result = Result.OBSERVED;
    return new Check("fallback-login", Category.ADMIN, result).fact("password", status);
  }

  /**
   * @param active Whether the development proxy option is active: set, with a plain password.
   */
  static Check localProxy(boolean active, Environment env) {
    Result result = active ? env.developmentOnly(Result.ATTENTION) : Result.OBSERVED;
    return new Check("local-proxy", Category.ADMIN, result).fact("active", active);
  }

  static Check configurationLoad(String status) {
    boolean failed = "reload-failed".equals(status) || "startup-failed".equals(status);
    return new Check("configuration-load", Category.BERLIOZ, failed ? Result.ATTENTION : Result.OBSERVED).fact("status", status);
  }

  /**
   * @param network {@code off}, {@code loopback} or {@code lan}, as Berlioz parses it.
   */
  static Check controlNetwork(String network, Environment env) {
    Result result;
    if ("loopback".equals(network)) result = env.developmentOnly(Result.ATTENTION);
    else if ("lan".equals(network)) result = env == Environment.DEVELOPMENT ? Result.OBSERVED : Result.ATTENTION;
    else result = Result.OBSERVED;
    return new Check("control-network", Category.BERLIOZ, result).fact(FACT_VALUE, network);
  }

  static Check controlKey(boolean configured) {
    return new Check("control-key", Category.BERLIOZ, Result.OBSERVED).fact(FACT_CONFIGURED, configured);
  }

  /**
   * @param detail {@code minimal}, {@code standard} or {@code full}, as Berlioz parses it.
   */
  static Check errorDetail(String detail, Environment env) {
    Result result = "full".equals(detail) ? env.developmentOnly(Result.ATTENTION) : Result.OBSERVED;
    return new Check("error-detail", Category.BERLIOZ, result).fact(FACT_VALUE, detail);
  }

  static Check profiling(boolean enabled, Environment env) {
    Result result = enabled ? env.developmentOnly(Result.ATTENTION) : Result.OBSERVED;
    return new Check("profiling", Category.BERLIOZ, result).fact("enabled", enabled);
  }

  /**
   * Each count is a number of appenders.
   *
   * @param neverRolled  Those with a file that only grows.
   * @param neverDeleted Those whose archives are never deleted.
   * @param timeLimited  Those that keep archives for a number of periods, whatever their size.
   * @param sizeLimited  Those that limit the size and the number of files.
   * @param unknown      Those whose limits are not known.
   * @return attention when a file grows or its archives accumulate without limit, except in
   *   development; otherwise verify when the limits are unknown, or do not include a size.
   */
  static Check logRetention(int neverRolled, int neverDeleted, int timeLimited, int sizeLimited, int unknown, Environment env) {
    Result result;
    if (neverRolled + neverDeleted > 0 && env != Environment.DEVELOPMENT) result = env.developmentOnly(Result.ATTENTION);
    else if (unknown > 0) result = Result.VERIFY;
    else if (timeLimited > 0) result = env.developmentOnly(Result.VERIFY);
    else result = Result.OBSERVED;
    return new Check("log-retention", Category.LOGGING, result)
        .fact("never-rolled", neverRolled).fact("never-deleted", neverDeleted)
        .fact("time-limited", timeLimited).fact("size-limited", sizeLimited).fact("unknown", unknown);
  }

  /**
   * @param exposed The number of appenders whose files are in the web application, outside
   *   {@code WEB-INF} and {@code META-INF}.
   * @param unknown The number of appenders whose files are not known.
   */
  static Check logLocation(int exposed, int unknown) {
    // No mode needs its log files to be served: in every environment
    Result result;
    if (exposed > 0) result = Result.ATTENTION;
    else result = unknown > 0 ? Result.VERIFY : Result.OBSERVED;
    return new Check("log-location", Category.LOGGING, result).fact("exposed", exposed).fact("unknown", unknown);
  }

  /**
   * @param level  The effective level of the audit logger.
   * @param output Whether an appender that writes receives its events.
   * @return attention unless every record is written: operations are logged at {@code INFO}, refused
   *   operations and failed logins at {@code WARN}.
   */
  static Check auditLog(EventLevel level, boolean output) {
    String records;
    if (!output || level.compareTo(EventLevel.WARN) > 0) records = "none";
    else records = level == EventLevel.WARN ? "refused" : "all";
    return new Check("audit-log", Category.LOGGING, "all".equals(records) ? Result.OBSERVED : Result.ATTENTION)
        .fact("records", records).fact("level", level.toString()).fact("output", output);
  }

  /**
   * @param level The level of the root logger: {@code DEBUG} and {@code TRACE} are for development.
   */
  static Check logLevel(EventLevel level, Environment env) {
    boolean fine = level.compareTo(EventLevel.INFO) < 0;
    Result result = fine ? env.developmentOnly(Result.ATTENTION) : Result.OBSERVED;
    return new Check("log-level", Category.LOGGING, result).fact("level", level.toString());
  }

  /**
   * @param container {@code jetty}, {@code tomcat} or {@code other}.
   * @return always verify: the request log is set in the container's own configuration.
   */
  static Check requestLogRetention(String container) {
    return new Check("request-log-retention", Category.LOGGING, Result.VERIFY).fact(FACT_CONTAINER, container);
  }

  /**
   * @param modes The effective session tracking modes, in upper case.
   */
  static Check sessionTracking(List<String> modes, Environment env) {
    boolean url = modes.contains("URL");
    Result result = url && env != Environment.DEVELOPMENT ? Result.ATTENTION : Result.OBSERVED;
    return new Check("session-tracking", Category.SESSION, result).fact("modes", List.copyOf(modes));
  }

  /**
   * @param secure Whether the session cookie is configured {@code Secure}: {@code false} is also the
   *   value when nothing is configured, and the container can set it itself, so verify.
   */
  static Check sessionCookieSecure(boolean secure) {
    return new Check("session-cookie-secure", Category.SESSION, secure ? Result.OBSERVED : Result.VERIFY).fact(FACT_CONFIGURED, secure);
  }

  /**
   * @param httpOnly Whether the session cookie is configured {@code HttpOnly}: as {@link #sessionCookieSecure}.
   */
  static Check sessionCookieHttpOnly(boolean httpOnly) {
    return new Check("session-cookie-http-only", Category.SESSION, httpOnly ? Result.OBSERVED : Result.VERIFY).fact(FACT_CONFIGURED, httpOnly);
  }

  /**
   * @param name The name of the session cookie, if configured.
   * @return the standard prefix of its name: {@code host}, {@code secure} or {@code none}; the name
   *   only with a standard prefix, which says something about the cookie: other names are the host's.
   */
  static Check sessionCookiePrefix(@Nullable String name) {
    String prefix = cookiePrefix(name);
    Check check = new Check("session-cookie-prefix", Category.SESSION, Result.OBSERVED).fact("prefix", prefix);
    if (!"none".equals(prefix)) check.fact("name", name);
    return check;
  }

  private static String cookiePrefix(@Nullable String name) {
    if (name == null) return "none";
    if (name.startsWith("__Host-")) return "host";
    if (name.startsWith("__Secure-")) return "secure";
    return "none";
  }

  /**
   * @param minutes The session timeout; zero or less: sessions do not expire.
   */
  static Check sessionTimeout(int minutes) {
    return new Check("session-timeout", Category.SESSION, Result.OBSERVED).fact("minutes", minutes);
  }

  /**
   * @param servlet {@code active}, {@code disabled} or {@code none}.
   * @param mapped  Whether an active JSP servlet has URL patterns.
   * @param handler The most exposed handler of the JSP extensions ({@link ContainerServlets#HANDLERS}).
   */
  static Check jspServlet(String servlet, boolean mapped, String handler) {
    boolean active = "active".equals(servlet);
    // Whether the host uses JSP, or has JSP files that the default servlet would serve, cannot be
    // established: in every environment
    boolean verify = active && mapped || "default".equals(handler) || "other".equals(handler);
    Check check = new Check("jsp-servlet", Category.CONTAINER, verify ? Result.VERIFY : Result.OBSERVED).fact(FACT_SERVLET, servlet);
    if (active) check.fact("mapped", mapped);
    return check.fact("handler", handler);
  }

  /**
   * @param servlet {@code jetty}, {@code tomcat}, {@code other} or {@code none}.
   * @param allowed Whether the default servlet lists directories; {@code null} when unknown.
   */
  static Check directoryListing(String servlet, @Nullable Boolean allowed) {
    // In web.xml or the container's defaults, which every mode shares: in every environment
    return new Check("directory-listing", Category.CONTAINER, containerResult(servlet, allowed))
        .fact(FACT_SERVLET, servlet).fact("allowed", allowed);
  }

  /**
   * @param servlet  {@code jetty}, {@code tomcat}, {@code other} or {@code none}.
   * @param writable Whether the default servlet accepts {@code PUT} and {@code DELETE}; {@code null} when unknown.
   */
  static Check defaultServletWrites(String servlet, @Nullable Boolean writable) {
    return new Check("default-servlet-writes", Category.CONTAINER, containerResult(servlet, writable))
        .fact(FACT_SERVLET, servlet).fact("writable", writable);
  }

  /**
   * @param container {@code jetty}, {@code tomcat} or {@code other}.
   * @return always verify: the {@code Server} header is set in the container's own configuration.
   */
  static Check serverHeader(String container) {
    return new Check("server-header", Category.CONTAINER, Result.VERIFY).fact(FACT_CONTAINER, container);
  }

  /**
   * @param container {@code jetty}, {@code tomcat} or {@code other}.
   * @return always verify: the container's error pages are set in its own configuration.
   */
  static Check errorPages(String container) {
    return new Check("error-pages", Category.CONTAINER, Result.VERIFY).fact(FACT_CONTAINER, container);
  }

  /**
   * @return attention when a setting of the default servlet is on, verify when its defaults are unknown.
   */
  private static Result containerResult(String servlet, @Nullable Boolean on) {
    if ("other".equals(servlet)) return Result.VERIFY;
    return Boolean.TRUE.equals(on) ? Result.ATTENTION : Result.OBSERVED;
  }

  /**
   * @param secure Whether this request has the {@code https} scheme as the container sees it: plain
   *   HTTP may still be HTTPS to a proxy that does not forward the scheme, so verify.
   */
  static Check requestHttps(boolean secure) {
    return new Check("request-https", Category.TRANSPORT, secure ? Result.OBSERVED : Result.VERIFY).fact("secure", secure);
  }

  /**
   * @param address  The address of the client as the container reports it.
   * @param internal Whether it is loopback, private or link-local.
   * @param header   {@code x-forwarded-for} or {@code forwarded}, the header seen, {@code null} for none.
   * @param applied  Whether the container applied the forwarded address, {@code null} when unknown.
   * @return observed when applied, attention when a header was not applied (the address is the
   *   proxy's); without a header, observed for a public address, otherwise verify (a proxy that sends
   *   no header, or a local client), observed in development.
   */
  static Check clientAddress(String address, boolean internal, @Nullable String header, @Nullable Boolean applied, Environment env) {
    Result result;
    if (applied != null) result = applied ? Result.OBSERVED : Result.ATTENTION;
    else result = internal ? env.developmentOnly(Result.VERIFY) : Result.OBSERVED;
    return new Check("client-address", Category.TRANSPORT, result).fact("address", address).fact("internal", internal)
        .fact("header", header).fact("applied", applied);
  }

  /**
   * @return the checks of what is in front of the application, which it cannot see: always verify.
   */
  static List<Check> network() {
    return List.of(
        new Check("https-everywhere", Category.TRANSPORT, Result.VERIFY),
        new Check("proxy-restrictions", Category.TRANSPORT, Result.VERIFY),
        new Check("direct-access", Category.TRANSPORT, Result.VERIFY));
  }

}
