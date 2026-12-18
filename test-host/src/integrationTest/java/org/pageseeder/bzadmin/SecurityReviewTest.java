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
  private static final List<String> CHECKS = List.of("environment", "access-ceiling", "berlioz-mapping", "admin-filter",
      "admin-filter-coverage", "admin-filter-order", "fallback-login", "local-proxy", "configuration-load", "control-network",
      "control-key", "error-detail", "profiling", "log-retention", "log-location", "audit-log", "log-level",
      "request-log-retention", "session-tracking", "session-cookie-secure", "session-cookie-http-only",
      "session-cookie-prefix", "session-timeout", "jsp-servlet", "directory-listing", "default-servlet-writes",
      "server-header", "error-pages", "request-https", "client-address", "https-everywhere", "proxy-restrictions", "direct-access");

  /** The categories of the checks, in the same order. */
  private static final List<String> CATEGORIES = List.of("admin", "admin", "admin", "admin", "admin", "admin", "admin", "admin",
      "berlioz", "berlioz", "berlioz", "berlioz", "berlioz", "logging", "logging", "logging", "logging", "logging", "session", "session", "session", "session", "session",
      "container", "container", "container", "container", "container", "transport", "transport", "transport", "transport", "transport");

  @ParameterizedTest
  @EnumSource(HostExample.class)
  void reportsTheDeployment(HostExample example) throws Exception {
    try (BerliozHost host = BerliozHost.start(example)) {
      String operator = example.operators().get(0);
      BerliozHost admin = host.as(operator);
      Path config = host.webInf().resolve("config/" + example.config());
      String original = Files.readString(config);

      Document review = review(admin);
      assertEquals(CHECKS, attributes(review, "id"), example.name());
      assertEquals(CATEGORIES, attributes(review, "category"), example.name());
      assertEquals("default", xpath(review, "//security-review/@environment-source"));
      assertEquals("", xpath(review, "//security-review/@environment"));
      assertEquals("operate", check(review, "access-ceiling", "ceiling"));

      // The installations of docs/access.md: Berlioz by extension, the filter declared and covering it
      assertEquals("observed", check(review, "berlioz-mapping", "result"), example.name());
      assertEquals("extension", check(review, "berlioz-mapping", "value"));
      assertEquals("true", check(review, "admin-filter", "declared"));
      assertEquals("observed", check(review, "admin-filter-coverage", "result"));
      assertEquals("", check(review, "admin-filter-coverage", "uncovered"));
      assertEquals("verify", check(review, "admin-filter-order", "result"));

      // The configuration of the test hosts
      assertEquals(example == HostExample.FALLBACK ? "hash" : "none", check(review, "fallback-login", "password"));
      assertEquals("observed", check(review, "fallback-login", "result"));
      assertEquals("false", check(review, "local-proxy", "active"));
      assertEquals("ready", check(review, "configuration-load", "status"));
      assertEquals("off", check(review, "control-network", "value"));
      assertEquals("true", check(review, "control-key", "configured"));
      assertEquals("minimal", check(review, "error-detail", "value"));
      assertEquals("false", check(review, "profiling", "enabled"));

      // Logging: a plain file appender of the root logger, outside the web application
      assertEquals("1", check(review, "log-retention", "never-rolled"));
      assertEquals("0", check(review, "log-retention", "unknown"));
      assertEquals("verify", check(review, "log-retention", "result"));
      assertEquals("0", check(review, "log-location", "exposed"));
      assertEquals("observed", check(review, "log-location", "result"));
      assertEquals("all", check(review, "audit-log", "records"));
      assertEquals("observed", check(review, "audit-log", "result"));
      assertEquals("INFO", check(review, "log-level", "level"));
      assertEquals("observed", check(review, "log-level", "result"));
      assertEquals("verify", check(review, "request-log-retention", "result"));
      assertEquals(Container.tomcat() ? "tomcat" : "jetty", check(review, "request-log-retention", "container"));

      // Sessions: configured in web-container.xml, the container's defaults elsewhere
      if (example == HostExample.CONTAINER) {
        assertEquals("COOKIE", check(review, "session-tracking", "modes"));
        assertEquals("observed", check(review, "session-tracking", "result"));
        assertEquals("observed", check(review, "session-cookie-secure", "result"));
        assertEquals("observed", check(review, "session-cookie-http-only", "result"));
        assertEquals("host", check(review, "session-cookie-prefix", "prefix"));
        assertEquals("__Host-FIXTURESESSION", check(review, "session-cookie-prefix", "name"));
        assertEquals("20", check(review, "session-timeout", "minutes"));
      } else {
        assertTrue(check(review, "session-tracking", "modes").contains("URL"), example.name());
        assertEquals("attention", check(review, "session-tracking", "result"), "URL tracking without a hint");
        assertEquals("", check(review, "session-cookie-prefix", "name"));
      }

      // The container's servlets: Tomcat registers Jasper (on the test classpath, as a Tomcat has it)
      // and lists no directory by default; Jetty has no JSP engine here, and kickstart's web fragment
      // turns off its directory listings and lets servlets deliver welcome files (PrefixHostTest
      // has Jetty's defaults)
      if (Container.tomcat()) {
        assertEquals("active", check(review, "jsp-servlet", "servlet"));
        // What the JSP extensions reach is the host's mapping, not the overlay's: Jasper with Kickstart 0.14.7,
        // Berlioz's NotFoundServlet with Kickstart 0.14.8. Either way, the result follows the rule
        String handler = check(review, "jsp-servlet", "handler");
        if ("engine".equals(handler)) {
          assertEquals("true", check(review, "jsp-servlet", "mapped"));
          assertEquals("verify", check(review, "jsp-servlet", "result"));
        } else {
          assertEquals("not-found", handler);
          assertEquals("false", check(review, "jsp-servlet", "mapped"));
          assertEquals("observed", check(review, "jsp-servlet", "result"));
        }
        assertEquals("tomcat", check(review, "directory-listing", "servlet"));
        assertEquals("tomcat", check(review, "server-header", "container"));
      } else {
        assertEquals("disabled", check(review, "jsp-servlet", "servlet"));
        assertEquals("", check(review, "jsp-servlet", "mapped"));
        assertEquals("no-jsp", check(review, "jsp-servlet", "handler"));
        assertEquals("observed", check(review, "jsp-servlet", "result"));
        assertEquals("jetty", check(review, "directory-listing", "servlet"));
        assertEquals("jetty", check(review, "server-header", "container"));
      }
      assertEquals("false", check(review, "directory-listing", "allowed"));
      assertEquals("observed", check(review, "directory-listing", "result"));
      assertEquals("false", check(review, "default-servlet-writes", "writable"));
      assertEquals("observed", check(review, "default-servlet-writes", "result"));
      assertEquals("verify", check(review, "server-header", "result"));
      assertEquals("verify", check(review, "error-pages", "result"));

      // The welcome settings of Jetty's default servlet, on the Overview
      Document summary = parse(admin.get("/bzadmin/application.src").body());
      String container = "//application-summary/component[@name='container']";
      assertEquals(Container.tomcat() ? "" : "true", xpath(summary, "string(" + container + "/@welcome-servlets)"));
      assertEquals(Container.tomcat() ? "" : "false", xpath(summary, "string(" + container + "/@redirect-welcome)"));
      assertEquals(!Container.tomcat(), admin.get("/bzadmin/application.html").body().contains("Welcome files: also from servlets, by forward."));

      // HTTPS on the container, or behind the TLS-terminating proxy; plain HTTP for the host filter
      boolean https = example != HostExample.FILTER;
      assertEquals(String.valueOf(https), check(review, "request-https", "secure"), example.name());
      assertEquals(https ? "observed" : "verify", check(review, "request-https", "result"));
      // The client address: forwarded through the proxy, applied by Jetty's ForwardedRequestCustomizer
      // (which keeps the header) or Tomcat's RemoteIpValve (which removes it and marks the request);
      // otherwise from this machine without header, which may be a proxy's
      if (example.proxied()) {
        assertTrue(check(review, "client-address", "address").startsWith("198.1"), check(review, "client-address", "address"));
        assertEquals("false", check(review, "client-address", "internal"));
        assertEquals("true", check(review, "client-address", "applied"));
        assertEquals(Container.tomcat() ? "" : "x-forwarded-for", check(review, "client-address", "header"));
        assertEquals("observed", check(review, "client-address", "result"));
      } else {
        assertTrue(List.of("127.0.0.1", "0:0:0:0:0:0:0:1").contains(check(review, "client-address", "address")), example.name());
        assertEquals("true", check(review, "client-address", "internal"));
        assertEquals("", check(review, "client-address", "applied"));
        assertEquals("verify", check(review, "client-address", "result"));
        // A forwarded header that the container does not apply: the address is the proxy's
        Document forwarded = parse(admin.get(VIEW, "X-Forwarded-For", "203.0.113.5").body());
        assertEquals("x-forwarded-for", check(forwarded, "client-address", "header"));
        assertEquals("false", check(forwarded, "client-address", "applied"));
        assertEquals("attention", check(forwarded, "client-address", "result"));
        assertTrue(admin.get("/bzadmin/application.html?view=security", "Forwarded", "for=203.0.113.5").body()
            .contains("id=\"security-client-address\" data-result=\"attention\""), example.name());
      }
      for (String id : List.of("https-everywhere", "proxy-restrictions", "direct-access")) {
        assertEquals("verify", check(review, id, "result"), id);
      }

      // Production: development settings need attention
      environment(host, config, original, "production", "<berlioz profile=\"true\">");
      review = review(admin);
      assertEquals("production", xpath(review, "//security-review/@environment"));
      assertEquals("attention", check(review, "profiling", "result"));
      assertEquals("attention", check(review, "log-retention", "result"));
      assertTrue(admin.get("/bzadmin/application.html?view=security").body().contains("1 appender never rolled"), "The finding");
      // Development: expected
      environment(host, config, original, "development", "<berlioz profile=\"true\">");
      review = review(admin);
      assertEquals("observed", check(review, "profiling", "result"));
      assertEquals("observed", check(review, "log-retention", "result"));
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
      for (String category : List.of("admin", "berlioz", "logging", "session", "container", "transport")) {
        assertTrue(page.contains("id=\"security-category-" + category + "\""), category);
      }
      assertTrue(page.contains("popovertarget=\"security-info-control-key\""), "Why each check matters");
      assertTrue(page.contains("<summary>What to check</summary>"), "What to check for a check to verify");
      assertTrue(page.contains("id=\"security-action-only\""), "Only what needs action");
      assertFalse(page.contains("github.com"), "Self-contained: no external link");
      assertTrue(page.contains("id=\"security-outside\""), "Test from outside");
      assertTrue(page.contains("<a href=\"https://www.ssllabs.com/ssltest/\" rel=\"noreferrer\">"), "Plain links, without the host");
      assertTrue(page.contains("<a href=\"#security-outside\">"), "Linked from the checks to verify");
      assertTrue(page.matches("(?s).*<pre><code>curl -sI 'https?://[^'/]+/'</code></pre>.*"), "A command for the site: " + example.name());
      assertTrue(page.contains("<a href=\"https://internet.nl/\" rel=\"noreferrer\">"), "The domain");
      assertTrue(page.contains("<a href=\"https://testssl.sh/\" rel=\"noreferrer\">"), "TLS on a private network");
      assertTrue(page.matches("(?s).*<pre><code>curl -sI 'http://[^:'/]+/'</code></pre>.*"), "Plain HTTP on its default port: " + example.name());
      assertTrue(page.matches("(?s).*<pre><code>curl -sI 'https?://[^'/]+/bzadmin/application\\.html'</code></pre>.*"), "An admin page: " + example.name());
      assertTrue(page.matches("(?s).*<pre><code>testssl\\.sh 'https://[^'/]+'</code></pre>.*"), "A TLS test: " + example.name());
      assertTrue(page.contains("class=\"button small hollow security-command-copy\""), "A command to copy");
      if (example == HostExample.FALLBACK) {
        assertTrue(page.contains("<code>curl -sI '" + HostExample.PROXY_ORIGIN + "/'</code>"), "The site as the proxy forwards it");
        assertTrue(page.contains("<code>curl -sI '" + HostExample.PROXY_ORIGIN + "/bzadmin/application.html'</code>"), "The admin page as the proxy forwards it");
        assertTrue(page.contains("<code>testssl.sh '" + HostExample.PROXY_ORIGIN + "'</code>"), "The TLS test as the proxy forwards it");
      }
      assertTrue(page.contains("id=\"security-metrics\""), "Key metrics");
      assertTrue(page.contains(Container.tomcat() ? "set <code>maxDays</code>" : "<code>retainDays</code>"), "The container's request log");
      assertTrue(page.contains("id=\"security-server-header\" data-result=\"verify\""));
      if (example != HostExample.CONTAINER) {
        assertTrue(page.contains("id=\"security-session-tracking\" data-result=\"attention\""), example.name());
        assertTrue(page.contains("<summary>How to fix</summary>"), "How to fix a check that needs attention");
      }
      assertFalse(admin.get("/bzadmin/application.html").body().contains("id=\"security-category-admin\""), "Only in its view");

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

  /**
   * @return an attribute of every check, in order.
   */
  private static List<String> attributes(Document review, String attribute) throws Exception {
    List<String> values = new ArrayList<>();
    int count = Integer.parseInt(xpath(review, "count(//security-review/check)"));
    for (int i = 1; i <= count; i++) values.add(xpath(review, "string((//security-review/check)[" + i + "]/@" + attribute + ")"));
    return values;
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
