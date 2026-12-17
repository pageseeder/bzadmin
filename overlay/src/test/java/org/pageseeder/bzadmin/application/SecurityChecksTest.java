package org.pageseeder.bzadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.pageseeder.bzadmin.application.SecurityChecks.Environment.DEVELOPMENT;
import static org.pageseeder.bzadmin.application.SecurityChecks.Environment.PRODUCTION;
import static org.pageseeder.bzadmin.application.SecurityChecks.Environment.UNSET;
import static org.pageseeder.bzadmin.application.SecurityChecks.Result.ATTENTION;
import static org.pageseeder.bzadmin.application.SecurityChecks.Result.OBSERVED;
import static org.pageseeder.bzadmin.application.SecurityChecks.Result.VERIFY;

import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pageseeder.bzadmin.application.SecurityChecks.Category;
import org.pageseeder.bzadmin.application.SecurityChecks.Check;
import org.pageseeder.bzadmin.application.SecurityChecks.Environment;
import org.pageseeder.bzadmin.application.SecurityChecks.Hint;
import org.pageseeder.bzadmin.application.SecurityChecks.Result;
import org.pageseeder.bzadmin.log.EventLevel;

/**
 * The results of the Security view for each environment ({@code docs/design/security.md}).
 */
final class SecurityChecksTest {

  /**
   * A setting acceptable in development only: attention in production, observed in development,
   * verify without a hint.
   */
  private static void assertDevelopmentOnly(Function<Environment, Check> check) {
    assertEquals(ATTENTION, check.apply(PRODUCTION).result, "production");
    assertEquals(OBSERVED, check.apply(DEVELOPMENT).result, "development");
    assertEquals(VERIFY, check.apply(UNSET).result, "unset");
  }

  private static void assertEveryEnvironment(Result expected, Function<Environment, Check> check) {
    for (Environment env : Environment.values()) {
      assertEquals(expected, check.apply(env).result, env.name());
    }
  }

  @Test
  void readsTheEnvironmentHint() {
    assertEquals(UNSET, SecurityChecks.hint(null).environment);
    assertEquals("default", SecurityChecks.hint(null).source);
    assertEquals(PRODUCTION, SecurityChecks.hint(" Production ").environment);
    assertEquals(DEVELOPMENT, SecurityChecks.hint("development").environment);
    assertEquals("configured", SecurityChecks.hint("production").source);
  }

  @ParameterizedTest
  @ValueSource(strings = {"", "prod", "dev", "staging", "test"})
  void treatsAnInvalidHintAsUnset(String value) {
    Hint hint = SecurityChecks.hint(value);
    assertEquals(UNSET, hint.environment, value);
    assertEquals("invalid", hint.source, value);
    Check check = SecurityChecks.environment(hint);
    assertEquals(ATTENTION, check.result);
    assertFalse(check.facts.containsKey("value"), "The invalid value is not shown");
  }

  @Test
  void reportsAValidHint() {
    Check check = SecurityChecks.environment(SecurityChecks.hint("production"));
    assertEquals(OBSERVED, check.result);
    assertEquals("production", check.facts.get("value"));
    assertEquals(OBSERVED, SecurityChecks.environment(SecurityChecks.hint(null)).result);
  }

  @Test
  void flagsMappingProblemsInEveryEnvironment() {
    assertEquals(OBSERVED, SecurityChecks.berliozMapping("extension", false).result);
    Check none = SecurityChecks.berliozMapping("none", true);
    assertEquals(ATTENTION, none.result);
    assertEquals(true, none.facts.get("servlet-problem"));
    assertFalse(SecurityChecks.berliozMapping("prefix", false).facts.containsKey("servlet-problem"));
    assertEquals(OBSERVED, SecurityChecks.adminFilter(true).result);
    assertEquals(ATTENTION, SecurityChecks.adminFilter(false).result);
    assertEquals(OBSERVED, SecurityChecks.adminFilterCoverage(List.of(), false).result);
    Check uncovered = SecurityChecks.adminFilterCoverage(List.of("/xml/bzadmin/"), false);
    assertEquals(ATTENTION, uncovered.result);
    assertEquals(List.of("/xml/bzadmin/"), uncovered.facts.get("uncovered"));
    // Mapped to the servlets by name: covers what they serve
    Check byName = SecurityChecks.adminFilterCoverage(List.of("/xml/bzadmin/"), true);
    assertEquals(OBSERVED, byName.result);
    assertFalse(byName.facts.containsKey("uncovered"));
    // The dispatcher types and the order cannot be read
    assertEquals(VERIFY, SecurityChecks.adminFilterOrder().result);
  }

  @Test
  void flagsTheFallbackLogin() {
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.fallbackLogin("none", env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.fallbackLogin("hash", env));
    assertEveryEnvironment(ATTENTION, env -> SecurityChecks.fallbackLogin("incomplete", env));
    assertEveryEnvironment(ATTENTION, env -> SecurityChecks.fallbackLogin("invalid", env));
    assertDevelopmentOnly(env -> SecurityChecks.fallbackLogin("plain", env));
    assertDevelopmentOnly(env -> SecurityChecks.localProxy(true, env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.localProxy(false, env));
  }

  @Test
  void flagsAFailedConfigurationLoad() {
    assertEquals(ATTENTION, SecurityChecks.configurationLoad("reload-failed").result);
    assertEquals(ATTENTION, SecurityChecks.configurationLoad("startup-failed").result);
    assertEquals(OBSERVED, SecurityChecks.configurationLoad("ready").result);
    assertEquals(OBSERVED, SecurityChecks.configurationLoad("pending").result);
  }

  @Test
  void flagsAPermissiveControlNetwork() {
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.controlNetwork("off", env));
    assertDevelopmentOnly(env -> SecurityChecks.controlNetwork("loopback", env));
    assertEquals(ATTENTION, SecurityChecks.controlNetwork("lan", PRODUCTION).result);
    assertEquals(ATTENTION, SecurityChecks.controlNetwork("lan", UNSET).result);
    assertEquals(OBSERVED, SecurityChecks.controlNetwork("lan", DEVELOPMENT).result);
  }

  @Test
  void flagsLogFilesWithoutLimit() {
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.logRetention(0, 0, 0, 0, 0, env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.logRetention(0, 0, 0, 2, 0, env));
    assertDevelopmentOnly(env -> SecurityChecks.logRetention(1, 0, 0, 1, 0, env));
    assertDevelopmentOnly(env -> SecurityChecks.logRetention(0, 1, 1, 0, 0, env));
    // Limited by age only: the size cap cannot be read
    assertEquals(VERIFY, SecurityChecks.logRetention(0, 0, 1, 0, 0, PRODUCTION).result);
    assertEquals(VERIFY, SecurityChecks.logRetention(0, 0, 1, 0, 0, UNSET).result);
    assertEquals(OBSERVED, SecurityChecks.logRetention(0, 0, 1, 0, 0, DEVELOPMENT).result);
    // Unknown limits, without hiding a file that has none
    assertEveryEnvironment(VERIFY, env -> SecurityChecks.logRetention(0, 0, 0, 1, 1, env));
    assertEquals(ATTENTION, SecurityChecks.logRetention(1, 0, 0, 0, 1, PRODUCTION).result);
    Check check = SecurityChecks.logRetention(1, 2, 3, 4, 5, PRODUCTION);
    assertEquals(Category.LOGGING, check.category);
    assertEquals(List.of("never-rolled", "never-deleted", "time-limited", "size-limited", "unknown"), List.copyOf(check.facts.keySet()));
    assertEquals(List.of(1, 2, 3, 4, 5), List.copyOf(check.facts.values()));
  }

  @Test
  void flagsLogFilesInTheWebApplication() {
    assertEquals(OBSERVED, SecurityChecks.logLocation(0, 0).result);
    assertEquals(VERIFY, SecurityChecks.logLocation(0, 1).result);
    assertEquals(ATTENTION, SecurityChecks.logLocation(1, 1).result);
  }

  @Test
  void flagsAnAuditLogThatLosesRecords() {
    for (EventLevel level : List.of(EventLevel.TRACE, EventLevel.DEBUG, EventLevel.INFO)) {
      assertEquals(OBSERVED, SecurityChecks.auditLog(level, true).result, level.name());
      assertEquals("all", SecurityChecks.auditLog(level, true).facts.get("records"));
    }
    Check warn = SecurityChecks.auditLog(EventLevel.WARN, true);
    assertEquals(ATTENTION, warn.result);
    assertEquals("refused", warn.facts.get("records"));
    assertEquals("none", SecurityChecks.auditLog(EventLevel.ERROR, true).facts.get("records"));
    assertEquals("none", SecurityChecks.auditLog(EventLevel.OFF, true).facts.get("records"));
    Check nowhere = SecurityChecks.auditLog(EventLevel.INFO, false);
    assertEquals(ATTENTION, nowhere.result);
    assertEquals("none", nowhere.facts.get("records"));
  }

  @Test
  void flagsAFineRootLevel() {
    assertDevelopmentOnly(env -> SecurityChecks.logLevel(EventLevel.TRACE, env));
    assertDevelopmentOnly(env -> SecurityChecks.logLevel(EventLevel.DEBUG, env));
    for (EventLevel level : List.of(EventLevel.INFO, EventLevel.WARN, EventLevel.ERROR, EventLevel.OFF)) {
      assertEveryEnvironment(OBSERVED, env -> SecurityChecks.logLevel(level, env));
    }
    assertEquals("DEBUG", SecurityChecks.logLevel(EventLevel.DEBUG, PRODUCTION).facts.get("level"));
  }

  @Test
  void judgesTheClientAddressFromItsForwarding() {
    // Applied, by Jetty (the header lists the address) or Tomcat (which marks the request)
    Check applied = SecurityChecks.clientAddress("198.18.0.1", false, "x-forwarded-for", true, PRODUCTION);
    assertEquals(OBSERVED, applied.result);
    assertEquals(Category.TRANSPORT, applied.category);
    assertEquals(List.of("address", "internal", "header", "applied"), List.copyOf(applied.facts.keySet()));
    assertEquals(OBSERVED, SecurityChecks.clientAddress("198.18.0.1", false, null, true, UNSET).result);
    // A header not applied: the proxy's address, in every environment
    for (Environment env : Environment.values()) {
      assertEquals(ATTENTION, SecurityChecks.clientAddress("127.0.0.1", true, "forwarded", false, env).result, env.name());
    }
    // No header: a public address is the client's; an internal one may be a proxy's
    assertEquals(OBSERVED, SecurityChecks.clientAddress("203.0.113.7", false, null, null, PRODUCTION).result);
    assertEquals(VERIFY, SecurityChecks.clientAddress("127.0.0.1", true, null, null, PRODUCTION).result);
    assertEquals(VERIFY, SecurityChecks.clientAddress("10.0.0.7", true, null, null, UNSET).result);
    assertEquals(OBSERVED, SecurityChecks.clientAddress("127.0.0.1", true, null, null, DEVELOPMENT).result);
    assertEquals(List.of("address", "internal"), List.copyOf(SecurityChecks.clientAddress("127.0.0.1", true, null, null, UNSET).facts.keySet()));
  }

  @Test
  void reportsFactsWithoutJudgement() {
    assertEquals(OBSERVED, SecurityChecks.controlKey(true).result);
    assertEquals(OBSERVED, SecurityChecks.controlKey(false).result);
    assertEquals(OBSERVED, SecurityChecks.sessionTimeout(0).result);
    assertEquals(OBSERVED, SecurityChecks.sessionTimeout(600).result);
    assertEquals(OBSERVED, SecurityChecks.accessCeiling("view", "configured").result);
    assertEquals(OBSERVED, SecurityChecks.requestHttps(true).result);
    // Plain HTTP to the container may be HTTPS to a proxy that does not forward the scheme
    assertEquals(VERIFY, SecurityChecks.requestHttps(false).result);
    for (Check check : SecurityChecks.network()) assertEquals(VERIFY, check.result, check.id);
  }

  @Test
  void flagsDiagnosticSettings() {
    assertDevelopmentOnly(env -> SecurityChecks.errorDetail("full", env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.errorDetail("minimal", env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.errorDetail("standard", env));
    assertDevelopmentOnly(env -> SecurityChecks.profiling(true, env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.profiling(false, env));
  }

  @Test
  void flagsUrlSessionTracking() {
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.sessionTracking(List.of("COOKIE"), env));
    assertEquals(ATTENTION, SecurityChecks.sessionTracking(List.of("COOKIE", "URL"), PRODUCTION).result);
    assertEquals(ATTENTION, SecurityChecks.sessionTracking(List.of("COOKIE", "URL"), UNSET).result);
    assertEquals(OBSERVED, SecurityChecks.sessionTracking(List.of("COOKIE", "URL"), DEVELOPMENT).result);
  }

  @Test
  void neverFlagsTheSessionCookie() {
    assertEquals(OBSERVED, SecurityChecks.sessionCookieSecure(true).result);
    assertEquals(OBSERVED, SecurityChecks.sessionCookieHttpOnly(true).result);
    // false is also the value when nothing is configured
    assertEquals(VERIFY, SecurityChecks.sessionCookieSecure(false).result);
    assertEquals(VERIFY, SecurityChecks.sessionCookieHttpOnly(false).result);
    assertEquals(OBSERVED, SecurityChecks.sessionCookiePrefix(null).result);
  }

  @Test
  void asksToVerifyAMappedJspServlet() {
    Check mapped = SecurityChecks.jspServlet("active", true, "engine");
    assertEquals(VERIFY, mapped.result);
    assertEquals(true, mapped.facts.get("mapped"));
    assertEquals("engine", mapped.facts.get("handler"));
    // Mapped to other URL patterns than the JSP extensions
    assertEquals(VERIFY, SecurityChecks.jspServlet("active", true, "not-found").result);
    assertEquals(OBSERVED, SecurityChecks.jspServlet("active", false, "not-found").result);
    Check disabled = SecurityChecks.jspServlet("disabled", false, "no-jsp");
    assertEquals(OBSERVED, disabled.result);
    assertFalse(disabled.facts.containsKey("mapped"), "Only with an active servlet");
    assertEquals(OBSERVED, SecurityChecks.jspServlet("none", false, "none").result);
  }

  @Test
  void asksToVerifyTheJspExtensionsThatReachAnotherServlet() {
    // The default servlet would serve the source of JSP files
    assertEquals(VERIFY, SecurityChecks.jspServlet("none", false, "default").result);
    assertEquals(VERIFY, SecurityChecks.jspServlet("disabled", false, "default").result);
    assertEquals(VERIFY, SecurityChecks.jspServlet("none", false, "other").result);
    assertEquals(OBSERVED, SecurityChecks.jspServlet("disabled", false, "not-found").result);
  }

  @Test
  void flagsDirectoryListingsInEveryEnvironment() {
    assertEquals(ATTENTION, SecurityChecks.directoryListing("jetty", true).result);
    assertEquals(ATTENTION, SecurityChecks.directoryListing("tomcat", true).result);
    assertEquals(OBSERVED, SecurityChecks.directoryListing("jetty", false).result);
    assertEquals(OBSERVED, SecurityChecks.directoryListing("none", null).result);
    Check other = SecurityChecks.directoryListing("other", null);
    assertEquals(VERIFY, other.result, "Unknown defaults");
    assertFalse(other.facts.containsKey("allowed"));
  }

  @Test
  void flagsAWritableDefaultServletInEveryEnvironment() {
    assertEquals(ATTENTION, SecurityChecks.defaultServletWrites("tomcat", true).result);
    assertEquals(OBSERVED, SecurityChecks.defaultServletWrites("tomcat", false).result);
    assertEquals(OBSERVED, SecurityChecks.defaultServletWrites("jetty", false).result);
    assertEquals(OBSERVED, SecurityChecks.defaultServletWrites("none", null).result);
    assertEquals(VERIFY, SecurityChecks.defaultServletWrites("other", null).result);
  }

  @Test
  void asksToVerifyTheContainerConfiguration() {
    for (String container : new String[]{"jetty", "tomcat", "other"}) {
      for (Check check : List.of(SecurityChecks.requestLogRetention(container),
          SecurityChecks.serverHeader(container), SecurityChecks.errorPages(container))) {
        assertEquals(VERIFY, check.result, container);
        assertEquals(container, check.facts.get("container"));
      }
    }
  }

  @Test
  void showsOnlyAStandardCookiePrefix() {
    Check host = SecurityChecks.sessionCookiePrefix("__Host-JSESSIONID");
    assertEquals("host", host.facts.get("prefix"));
    assertEquals("__Host-JSESSIONID", host.facts.get("name"));
    assertEquals("secure", SecurityChecks.sessionCookiePrefix("__Secure-id").facts.get("prefix"));
    Check other = SecurityChecks.sessionCookiePrefix("MYAPPSESSION");
    assertEquals("none", other.facts.get("prefix"));
    assertFalse(other.facts.containsKey("name"));
  }

  @Test
  void groupsTheChecksByCategory() {
    assertEquals(Category.ADMIN, SecurityChecks.localProxy(false, UNSET).category);
    assertEquals(Category.BERLIOZ, SecurityChecks.profiling(false, UNSET).category);
    assertEquals(Category.SESSION, SecurityChecks.sessionCookieSecure(true).category);
    assertEquals(Category.CONTAINER, SecurityChecks.errorPages("jetty").category);
    for (Check check : SecurityChecks.network()) assertEquals(Category.TRANSPORT, check.category, check.id);
  }

}
