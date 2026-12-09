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
import org.pageseeder.bzadmin.application.SecurityChecks.Check;
import org.pageseeder.bzadmin.application.SecurityChecks.Environment;
import org.pageseeder.bzadmin.application.SecurityChecks.Hint;
import org.pageseeder.bzadmin.application.SecurityChecks.Result;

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
    List<String> none = List.of();
    assertEquals(VERIFY, SecurityChecks.adminMappings("extension", false, true, none, false).result);
    assertEquals(ATTENTION, SecurityChecks.adminMappings("none", true, true, none, false).result);
    assertEquals(ATTENTION, SecurityChecks.adminMappings("extension", false, false, none, false).result);
    Check uncovered = SecurityChecks.adminMappings("prefix", false, true, List.of("/xml/bzadmin/"), false);
    assertEquals(ATTENTION, uncovered.result);
    assertEquals(List.of("/xml/bzadmin/"), uncovered.facts.get("uncovered"));
    // Mapped to the servlets by name: covers what they serve
    assertEquals(VERIFY, SecurityChecks.adminMappings("prefix", false, true, List.of("/xml/bzadmin/"), true).result);
  }

  @Test
  void flagsTheFallbackLogin() {
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.fallbackLogin("none", false, env));
    assertEveryEnvironment(OBSERVED, env -> SecurityChecks.fallbackLogin("hash", false, env));
    assertEveryEnvironment(ATTENTION, env -> SecurityChecks.fallbackLogin("incomplete", false, env));
    assertEveryEnvironment(ATTENTION, env -> SecurityChecks.fallbackLogin("invalid", false, env));
    assertDevelopmentOnly(env -> SecurityChecks.fallbackLogin("plain", false, env));
    assertDevelopmentOnly(env -> SecurityChecks.fallbackLogin("plain", true, env));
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
  void reportsFactsWithoutJudgement() {
    assertEquals(OBSERVED, SecurityChecks.controlKey(true).result);
    assertEquals(OBSERVED, SecurityChecks.controlKey(false).result);
    assertEquals(OBSERVED, SecurityChecks.sessionTimeout(0).result);
    assertEquals(OBSERVED, SecurityChecks.sessionTimeout(600).result);
    assertEquals(OBSERVED, SecurityChecks.accessCeiling("view", "configured").result);
    assertEquals(VERIFY, SecurityChecks.transport(true).result);
    assertEquals(VERIFY, SecurityChecks.transport(false).result);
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
    assertEquals(OBSERVED, SecurityChecks.sessionCookie(true, true, null).result);
    // false is also the value when nothing is configured
    assertEquals(VERIFY, SecurityChecks.sessionCookie(false, true, null).result);
    assertEquals(VERIFY, SecurityChecks.sessionCookie(true, false, null).result);
    assertEquals(VERIFY, SecurityChecks.sessionCookie(false, false, null).result);
  }

  @Test
  void asksToVerifyAMappedJspServlet() {
    Check mapped = SecurityChecks.jspServlet("active", true);
    assertEquals(VERIFY, mapped.result);
    assertEquals(true, mapped.facts.get("mapped"));
    assertEquals(OBSERVED, SecurityChecks.jspServlet("active", false).result);
    Check disabled = SecurityChecks.jspServlet("disabled", false);
    assertEquals(OBSERVED, disabled.result);
    assertFalse(disabled.facts.containsKey("mapped"), "Only with an active servlet");
    assertEquals(OBSERVED, SecurityChecks.jspServlet("none", false).result);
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
      Check check = SecurityChecks.containerConfiguration(container);
      assertEquals(VERIFY, check.result, container);
      assertEquals(container, check.facts.get("container"));
    }
  }

  @Test
  void showsOnlyAStandardCookiePrefix() {
    assertEquals("__Host-JSESSIONID", SecurityChecks.sessionCookie(true, true, "__Host-JSESSIONID").facts.get("name"));
    assertEquals("__Secure-id", SecurityChecks.sessionCookie(true, true, "__Secure-id").facts.get("name"));
    assertFalse(SecurityChecks.sessionCookie(true, true, "MYAPPSESSION").facts.containsKey("name"));
  }

}
