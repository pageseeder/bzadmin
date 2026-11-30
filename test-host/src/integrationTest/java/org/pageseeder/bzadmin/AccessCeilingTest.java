package org.pageseeder.bzadmin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.pageseeder.bzadmin.PackagedHostTest.parse;
import static org.pageseeder.bzadmin.PackagedHostTest.xpath;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.w3c.dom.Document;

import org.jspecify.annotations.Nullable;

/**
 * The ceiling of {@code berlioz.admin.access} for every host example: set in the configuration of
 * the host and applied by a reload with the control key, on a URL outside the admin services.
 */
final class AccessCeilingTest {

  /** The control key in the configuration of the test hosts. */
  private static final String[] CONTROL_KEY = {"Authorization", "Berlioz fixture-secret-control-key"};

  /** The message of an operation refused by the ceiling {@code view} (AdminFilter.OPERATIONS_DISABLED). */
  private static final String DISABLED =
      "Berlioz administration operations are disabled by its configuration (berlioz.admin.access=view).";

  /** The message of a request denied by the filter (AdminFilter.DENIED). */
  private static final String DENIED = "Access to Berlioz administration is not configured for this request.";

  private static final String CACHE_CLEAR = "/bzadmin/api/cache/clear.xml";

  private static final String RELOAD = "/bzadmin/api/config/reload.xml";

  @ParameterizedTest
  @EnumSource(HostExample.class)
  void capsTheAccessGranted(HostExample example) throws Exception {
    try (BerliozHost host = BerliozHost.start(example)) {
      Path config = host.webInf().resolve("config/" + example.config());
      String original = Files.readString(config);
      String operator = example.operators().get(0);
      @Nullable String viewer = example.viewers().isEmpty() ? null : example.viewers().get(0);

      // Not set: operate, the default
      Document summary = summary(host.as(operator));
      assertEquals("operate", xpath(summary, "//access/@ceiling"), example.name());
      assertEquals("default", xpath(summary, "//access/@ceiling-source"), example.name());
      assertEquals("operate", xpath(summary, "//access/@permission"), example.name());
      assertTrue(host.as(operator).get("/bzadmin/application.html").body().contains("Access ceiling"));

      // view: reads, but no operation, even for an operator
      ceiling(host, config, original, "view");
      summary = summary(host.as(operator));
      assertEquals("view", xpath(summary, "//access/@ceiling"), example.name());
      assertEquals("configured", xpath(summary, "//access/@ceiling-source"), example.name());
      assertEquals("view", xpath(summary, "//access/@permission"), example.name());
      Document control = parse(host.as(operator).get("/bzadmin/config.src").body());
      assertEquals("false", xpath(control, "//berlioz-control/@authorized"), example.name());
      assertEquals("view", xpath(control, "//berlioz-control/@ceiling"), example.name());
      assertTrue(host.as(operator).get("/bzadmin/config.html").body()
          .contains("Operations are disabled by the configuration (berlioz.admin.access=view)"), example.name());
      for (String path : new String[]{CACHE_CLEAR, RELOAD, "/bzadmin/api/config/password/hash.xml"}) {
        String form = RELOAD.equals(path) ? "berlioz-reload=config" : "";
        HttpResponse<String> refused = host.as(operator).post(path, form);
        assertEquals(403, refused.statusCode(), example + ": " + path);
        assertEquals(DISABLED, refused.body(), example + ": " + path);
        assertEquals("text/plain;charset=utf-8", refused.headers().firstValue("Content-Type").orElse("")
            .replace(" ", "").toLowerCase(), example + ": " + path);
      }
      if (viewer != null) {
        // A viewer lacks the permission: refused as before, and the ceiling is not their reason
        HttpResponse<String> refused = host.as(viewer).post(CACHE_CLEAR, "");
        assertEquals(403, refused.statusCode(), example.name());
        assertTrue(refused.body().contains(DENIED), example.name());
        assertEquals("", xpath(parse(host.as(viewer).get("/bzadmin/config.src").body()), "//berlioz-control/@ceiling"));
      }

      // off: 404 before any login, for every method, and the root is not redirected
      ceiling(host, config, original, "off");
      for (String path : new String[]{"/bzadmin/application.html", "/bzadmin/config.src", "/bzadmin/config.json", "/bzadmin/"}) {
        assertNotFound(host.as(operator).get(path), example + ": " + path);
        assertEquals(404, host.as(operator).send("HEAD", path, null).statusCode(), example + ": HEAD " + path);
      }
      assertNotFound(host.as(operator).post(CACHE_CLEAR, ""), example + ": POST");
      assertNotFound(host.as(operator).post(RELOAD, "berlioz-reload=config"), example + ": control");
      assertNotFound(host.as(operator).get("/fixture-forward/config.src"), example + ": forward");
      HttpResponse<String> anonymous = host.as(null).get("/bzadmin/config.src");
      if (example == HostExample.CONTAINER) {
        // The container's constraint answers before the filter (docs/access.md)
        assertEquals(401, anonymous.statusCode(), example.name());
      } else {
        // No challenge of the fallback login
        assertNotFound(anonymous, example + ": anonymous");
        assertTrue(anonymous.headers().firstValue("WWW-Authenticate").isEmpty(), example.name());
      }
      // The guard: generators outside the admin services, and an include the filter does not see
      assertNotFound(host.as(operator).get("/fixture/admin/read.xml"), example + ": generators");
      assertNoAdminData(host.as(operator).get("/fixture-include/bzadmin/config").body(), example + ": include");

      // Trimmed and compared in lower case
      ceiling(host, config, original, " View ");
      assertEquals("view", xpath(summary(host.as(operator)), "//access/@ceiling"), example.name());

      // Any other value is off
      ceiling(host, config, original, "readonly");
      assertNotFound(host.as(operator).get("/bzadmin/config.src"), example + ": invalid");

      // Restored: operate again
      Files.writeString(config, original);
      reload(host);
      // An operation reaches its generator again (refused there: the passwords differ)
      HttpResponse<String> hash = host.as(operator).post("/bzadmin/api/config/password/hash.xml", "password=one&confirm=two");
      assertEquals(400, hash.statusCode(), example.name());
      assertTrue(hash.body().contains("no-password-hash"), example.name());
      assertEquals("operate", xpath(summary(host.as(operator)), "//access/@ceiling"), example.name());
      assertEquals("true", xpath(parse(host.as(operator).get("/bzadmin/config.src").body()), "//berlioz-control/@authorized"));
    }
  }

  /**
   * Sets the ceiling in the configuration of the host, and reloads it.
   */
  private static void ceiling(BerliozHost host, Path config, String original, String value) throws Exception {
    assertTrue(original.contains("<admin"), "The configuration has an admin element");
    Files.writeString(config, original.replaceFirst("<admin", "<admin access=\"" + value + "\""));
    reload(host);
  }

  /**
   * Reloads the configuration with the control key, outside the admin services (which the ceiling may
   * close).
   */
  private static void reload(BerliozHost host) throws Exception {
    HttpResponse<String> response = host.as(null).get("/fixture/render.xml?berlioz-reload=config", CONTROL_KEY);
    assertEquals("config", response.headers().firstValue("X-Berlioz-Reload").orElse(""), response.body());
  }

  private static Document summary(BerliozHost host) throws Exception {
    HttpResponse<String> response = host.get("/bzadmin/application.src");
    assertEquals(200, response.statusCode(), response.body());
    return parse(response.body());
  }

  /**
   * Not found: the host's 404 page (the test host's error service), with no admin data and none of
   * the messages of the filter.
   */
  private static void assertNotFound(HttpResponse<String> response, String label) {
    assertEquals(404, response.statusCode(), label);
    String body = response.body();
    assertNoAdminData(body, label);
    assertFalse(body.contains(DENIED) || body.contains("Sign in to use") || body.contains("operations are disabled"), label);
  }

  private static void assertNoAdminData(String body, String label) {
    assertFalse(body.contains("fixture.colour") || body.contains("\"colour\""), label);
    assertFalse(body.contains("berlioz.errors.handle"), label);
    assertFalse(body.contains("fixture-secret"), label);
    assertFalse(body.contains("page-bzadmin"), label);
  }

}
