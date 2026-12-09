package org.pageseeder.bzadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.pageseeder.bzadmin.PackagedHostTest.parse;
import static org.pageseeder.bzadmin.PackagedHostTest.xpath;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.w3c.dom.Document;

/**
 * The Security view of the Application page ({@code docs/design/security.md}) for every host
 * example: its facts from the descriptors and configuration of the test hosts, the environment hint
 * switched by a configuration reload, no secret in any format, and no session.
 */
final class SecurityReviewTest {

  /** The control key in the configuration of the test hosts. */
  private static final String[] CONTROL_KEY = {"Authorization", "Berlioz fixture-secret-control-key"};

  private static final String VIEW = "/bzadmin/application.src?view=security";

  /** The checks, in the order of the view. */
  private static final List<String> CHECKS = List.of("environment", "access-ceiling", "admin-mappings", "fallback-login",
      "configuration-load", "control-network", "control-key", "error-detail", "profiling", "session-tracking",
      "session-cookie", "session-timeout", "jsp-servlet", "directory-listing", "default-servlet-writes",
      "container-configuration", "transport");

  @ParameterizedTest
  @EnumSource(HostExample.class)
  void reportsTheDeployment(HostExample example) throws Exception {
    try (BerliozHost host = BerliozHost.start(example)) {
      String operator = example.operators().get(0);
      BerliozHost admin = host.as(operator);
      Path config = host.webInf().resolve("config/" + example.config());
      String original = Files.readString(config);

      Document review = review(admin);
      assertEquals(CHECKS, ids(review), example.name());
      assertEquals("default", xpath(review, "//security-review/@environment-source"));
      assertEquals("", xpath(review, "//security-review/@environment"));
      assertEquals("operate", check(review, "access-ceiling", "ceiling"));

      // The installations of docs/access.md: Berlioz by extension, the filter declared and covering it
      assertEquals("verify", check(review, "admin-mappings", "result"), example.name());
      assertEquals("extension", check(review, "admin-mappings", "berlioz"));
      assertEquals("declared", check(review, "admin-mappings", "filter"));
      assertEquals("", check(review, "admin-mappings", "uncovered"));

      // The configuration of the test hosts
      assertEquals(example == HostExample.FALLBACK ? "hash" : "none", check(review, "fallback-login", "password"));
      assertEquals("observed", check(review, "fallback-login", "result"));
      assertEquals("ready", check(review, "configuration-load", "status"));
      assertEquals("off", check(review, "control-network", "value"));
      assertEquals("true", check(review, "control-key", "configured"));
      assertEquals("minimal", check(review, "error-detail", "value"));
      assertEquals("false", check(review, "profiling", "enabled"));

      // Sessions: configured in web-container.xml, the container's defaults elsewhere
      if (example == HostExample.CONTAINER) {
        assertEquals("COOKIE", check(review, "session-tracking", "modes"));
        assertEquals("observed", check(review, "session-tracking", "result"));
        assertEquals("observed", check(review, "session-cookie", "result"));
        assertEquals("__Host-FIXTURESESSION", check(review, "session-cookie", "name"));
        assertEquals("20", check(review, "session-timeout", "minutes"));
      } else {
        assertTrue(check(review, "session-tracking", "modes").contains("URL"), example.name());
        assertEquals("attention", check(review, "session-tracking", "result"), "URL tracking without a hint");
        assertEquals("", check(review, "session-cookie", "name"));
      }

      // The container's servlets: Tomcat registers Jasper (on the test classpath, as a Tomcat has it)
      // and lists no directory by default; Jetty has no JSP engine here, and kickstart's web fragment
      // turns off its directory listings and lets servlets deliver welcome files (PrefixHostTest
      // has Jetty's defaults)
      if (Container.tomcat()) {
        assertEquals("active", check(review, "jsp-servlet", "servlet"));
        assertEquals("true", check(review, "jsp-servlet", "mapped"));
        assertEquals("verify", check(review, "jsp-servlet", "result"));
        assertEquals("tomcat", check(review, "directory-listing", "servlet"));
        assertEquals("tomcat", check(review, "container-configuration", "container"));
      } else {
        assertEquals("disabled", check(review, "jsp-servlet", "servlet"));
        assertEquals("", check(review, "jsp-servlet", "mapped"));
        assertEquals("observed", check(review, "jsp-servlet", "result"));
        assertEquals("jetty", check(review, "directory-listing", "servlet"));
        assertEquals("jetty", check(review, "container-configuration", "container"));
      }
      assertEquals("false", check(review, "directory-listing", "allowed"));
      assertEquals("observed", check(review, "directory-listing", "result"));
      assertEquals("false", check(review, "default-servlet-writes", "writable"));
      assertEquals("observed", check(review, "default-servlet-writes", "result"));
      assertEquals("verify", check(review, "container-configuration", "result"));

      // The welcome settings of Jetty's default servlet, on the Overview
      Document summary = parse(admin.get("/bzadmin/application.src").body());
      String container = "//application-summary/component[@name='container']";
      assertEquals(Container.tomcat() ? "" : "true", xpath(summary, "string(" + container + "/@welcome-servlets)"));
      assertEquals(Container.tomcat() ? "" : "false", xpath(summary, "string(" + container + "/@redirect-welcome)"));
      assertEquals(!Container.tomcat(), admin.get("/bzadmin/application.html").body().contains("Welcome files: also from servlets, by forward."));

      // HTTPS on the container, or behind the TLS-terminating proxy; plain HTTP for the host filter
      assertEquals(example == HostExample.FILTER ? "false" : "true", check(review, "transport", "request-secure"), example.name());
      assertEquals("verify", check(review, "transport", "result"));

      // Production: development settings need attention
      environment(host, config, original, "production", "<berlioz profile=\"true\">");
      review = review(admin);
      assertEquals("production", xpath(review, "//security-review/@environment"));
      assertEquals("attention", check(review, "profiling", "result"));
      // Development: expected
      environment(host, config, original, "development", "<berlioz profile=\"true\">");
      review = review(admin);
      assertEquals("observed", check(review, "profiling", "result"));
      assertEquals("observed", check(review, "session-tracking", "result"));
      // Invalid: as unset, and reported without its value
      environment(host, config, original, "fixture-secret-environment", "<berlioz>");
      review = review(admin);
      assertEquals("invalid", xpath(review, "//security-review/@environment-source"));
      assertEquals("attention", check(review, "environment", "result"));

      // No secret, no session: every format, and the page
      for (String format : new String[]{".src", ".xml", ".json", ".html"}) {
        HttpResponse<String> response = admin.get("/bzadmin/application" + format + "?view=security");
        assertEquals(200, response.statusCode(), format);
        assertFalse(response.body().contains("fixture-secret"), format);
        assertTrue(response.headers().allValues("Set-Cookie").isEmpty(), "No session: " + format);
      }
      String page = admin.get("/bzadmin/application.html?view=security").body();
      assertTrue(page.contains("aria-label=\"Security checks\""));
      assertTrue(page.contains("popovertarget=\"security-info-control-key\""), "An explanation of each check");
      assertFalse(page.contains("github.com"), "Self-contained: no external link");
      assertTrue(page.contains("id=\"security-metrics\""), "Key metrics");
      assertTrue(page.contains("id=\"security-container-configuration\" data-result=\"verify\""));
      if (example != HostExample.CONTAINER) {
        assertTrue(page.contains("id=\"security-session-tracking\" data-result=\"attention\""), example.name());
      }
      assertFalse(admin.get("/bzadmin/application.html").body().contains("aria-label=\"Security checks\""), "Only in its view");

      // A viewer can see it
      if (!example.viewers().isEmpty()) {
        assertEquals(200, host.as(example.viewers().get(0)).get(VIEW).statusCode());
      }

      Files.writeString(config, original);
      reload(host);
    }
  }

  private static Document review(BerliozHost host) throws Exception {
    HttpResponse<String> response = host.get(VIEW);
    assertEquals(200, response.statusCode(), response.body());
    return parse(response.body());
  }

  private static List<String> ids(Document review) throws Exception {
    List<String> ids = new ArrayList<>();
    int count = Integer.parseInt(xpath(review, "count(//security-review/check)"));
    for (int i = 1; i <= count; i++) ids.add(xpath(review, "string((//security-review/check)[" + i + "]/@id)"));
    return ids;
  }

  /**
   * @return the attribute of a check, "" when absent.
   */
  private static String check(Document review, String id, String attribute) throws Exception {
    return xpath(review, "string(//security-review/check[@id='" + id + "']/@" + attribute + ")");
  }

  /**
   * Sets the environment hint (and the start tag of the berlioz element) in the configuration of the
   * host, and reloads it.
   */
  private static void environment(BerliozHost host, Path config, String original, String value, String berlioz) throws Exception {
    assertTrue(original.contains("<admin") && original.contains("<berlioz>"), "The configuration has the elements");
    Files.writeString(config, original.replaceFirst("<admin", "<admin environment=\"" + value + "\"").replaceFirst("<berlioz>", berlioz));
    reload(host);
  }

  /**
   * Reloads the configuration with the control key, outside the admin services.
   */
  private static void reload(BerliozHost host) throws Exception {
    HttpResponse<String> response = host.as(null).get("/fixture/render.xml?berlioz-reload=config", CONTROL_KEY);
    assertEquals("config", response.headers().firstValue("X-Berlioz-Reload").orElse(""), response.body());
  }

}
