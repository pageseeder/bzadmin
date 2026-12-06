package org.pageseeder.bzadmin.application;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

/**
 * The rules of the Security view: the result of each check from its facts and the environment hint
 * ({@code docs/design/security.md}). No setting is read here.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 * @since 0.14.2
 */
final class SecurityChecks {

  /** The global property with the environment hint of the Security view. */
  static final String ENVIRONMENT = "berlioz.admin.environment";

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

  /** A check: its stable id, its result and its facts, in order. */
  static final class Check {

    final String id;

    final Result result;

    /** String, Boolean, Integer or a list of strings. */
    final Map<String, Object> facts = new LinkedHashMap<>();

    Check(String id, Result result) {
      this.id = id;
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
   * @param value The value of {@value #ENVIRONMENT}, {@code null} when not set.
   * @return the hint: an invalid value is {@link Environment#UNSET}.
   */
  static Hint hint(@Nullable String value) {
    if (value == null) return new Hint(Environment.UNSET, "default");
    switch (value.trim().toLowerCase(Locale.ROOT)) {
      case "development": return new Hint(Environment.DEVELOPMENT, "configured");
      case "production": return new Hint(Environment.PRODUCTION, "configured");
      default: return new Hint(Environment.UNSET, "invalid");
    }
  }

  static Check environment(Hint hint) {
    Result result = "invalid".equals(hint.source) ? Result.ATTENTION : Result.OBSERVED;
    Check check = new Check("environment", result);
    if (hint.environment != Environment.UNSET) check.fact("value", hint.environment.value());
    return check.fact("source", hint.source);
  }

  static Check accessCeiling(String ceiling, String source) {
    return new Check("access-ceiling", Result.OBSERVED).fact("ceiling", ceiling).fact("source", source);
  }

  /**
   * @param berlioz         How Berlioz is mapped: {@code extension}, {@code prefix} or {@code none}.
   * @param servletProblems Whether the servlet mappings prevent the admin pages from running.
   * @param declared        Whether the admin filter is declared.
   * @param uncovered       The admin roots that the filter does not cover.
   * @param byServletName   Whether the filter is mapped to servlets by name.
   */
  static Check adminMappings(String berlioz, boolean servletProblems, boolean declared, Collection<String> uncovered,
      boolean byServletName) {
    boolean problem = servletProblems || !declared || (!byServletName && !uncovered.isEmpty());
    Check check = new Check("admin-mappings", problem ? Result.ATTENTION : Result.VERIFY)
        .fact("berlioz", berlioz)
        .fact("filter", declared ? "declared" : "not-declared");
    if (servletProblems) check.fact("servlet-problem", true);
    if (!byServletName && !uncovered.isEmpty()) check.fact("uncovered", List.copyOf(uncovered));
    if (byServletName) check.fact("by-servlet-name", true);
    return check;
  }

  /**
   * @param password   The status of the fallback login, as {@code GetAdminLogin}.
   * @param localProxy Whether the development proxy option is active.
   */
  static Check fallbackLogin(String password, boolean localProxy, Environment env) {
    Result result;
    if ("incomplete".equals(password) || "invalid".equals(password)) result = Result.ATTENTION;
    else if ("plain".equals(password) || localProxy) result = env.developmentOnly(Result.ATTENTION);
    else result = Result.OBSERVED;
    Check check = new Check("fallback-login", result).fact("password", password);
    if (localProxy) check.fact("local-proxy", true);
    return check;
  }

  static Check configurationLoad(String status) {
    boolean failed = "reload-failed".equals(status) || "startup-failed".equals(status);
    return new Check("configuration-load", failed ? Result.ATTENTION : Result.OBSERVED).fact("status", status);
  }

  /**
   * @param network {@code off}, {@code loopback} or {@code lan}, as Berlioz parses it.
   */
  static Check controlNetwork(String network, Environment env) {
    Result result;
    if ("loopback".equals(network)) result = env.developmentOnly(Result.ATTENTION);
    else if ("lan".equals(network)) result = env == Environment.DEVELOPMENT ? Result.OBSERVED : Result.ATTENTION;
    else result = Result.OBSERVED;
    return new Check("control-network", result).fact("value", network);
  }

  static Check controlKey(boolean configured) {
    return new Check("control-key", Result.OBSERVED).fact("configured", configured);
  }

  /**
   * @param detail {@code minimal}, {@code standard} or {@code full}, as Berlioz parses it.
   */
  static Check errorDetail(String detail, Environment env) {
    Result result = "full".equals(detail) ? env.developmentOnly(Result.ATTENTION) : Result.OBSERVED;
    return new Check("error-detail", result).fact("value", detail);
  }

  static Check profiling(boolean enabled, Environment env) {
    Result result = enabled ? env.developmentOnly(Result.ATTENTION) : Result.OBSERVED;
    return new Check("profiling", result).fact("enabled", enabled);
  }

  /**
   * @param modes The effective session tracking modes, in upper case.
   */
  static Check sessionTracking(List<String> modes, Environment env) {
    boolean url = modes.contains("URL");
    Result result = url && env != Environment.DEVELOPMENT ? Result.ATTENTION : Result.OBSERVED;
    return new Check("session-tracking", result).fact("modes", List.copyOf(modes));
  }

  /**
   * @param name The name of the session cookie, if configured.
   */
  static Check sessionCookie(boolean secure, boolean httpOnly, @Nullable String name) {
    Check check = new Check("session-cookie", secure && httpOnly ? Result.OBSERVED : Result.VERIFY)
        .fact("secure", secure)
        .fact("http-only", httpOnly);
    // Only a standard prefix, which says something about the cookie: other names are the host's
    if (name != null && (name.startsWith("__Host-") || name.startsWith("__Secure-"))) check.fact("name", name);
    return check;
  }

  /**
   * @param minutes The session timeout; zero or less: sessions do not expire.
   */
  static Check sessionTimeout(int minutes) {
    return new Check("session-timeout", Result.OBSERVED).fact("minutes", minutes);
  }

  static Check transport(boolean secure) {
    return new Check("transport", Result.VERIFY).fact("request-secure", secure);
  }

}
