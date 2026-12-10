package org.pageseeder.bzadmin.application;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.Cacheable;
import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;

/**
 * The host's main Java package root, from the global property {@code berlioz.admin.app-package},
 * which the admin pages label {@code [app]} wherever they abbreviate class and logger names (Logs,
 * Application and Services).
 *
 * <p>The value is trimmed and must be a Java package name: identifiers separated by dots. Any other
 * value is treated as not set and reported as {@code invalid}, without the value.
 *
 * <p>Its ETag is its output, so that it does not make the services that include it uncacheable;
 * denied, it has none.
 *
 * <pre>{@code
 * <application-package root="com.example.shop"/>
 * <application-package/>
 * <application-package invalid="true"/>
 * }</pre>
 *
 * @author Christophe Lauret
 * @version 0.14.2
 * @since 0.14.2
 */
public final class GetApplicationPackage implements Generator, Cacheable {

  /** The global property naming the host's main package root. */
  static final String PROPERTY = "berlioz.admin.app-package";

  @Override
  public @Nullable String getETag(Request req) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return null;
    @Nullable String value = GlobalSettings.get(PROPERTY);
    @Nullable String root = root(value);
    if (root != null) return "root-" + root;
    return isSet(value) ? "invalid" : "none";
  }

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    @Nullable String value = GlobalSettings.get(PROPERTY);
    out.startObject("application-package");
    @Nullable String root = root(value);
    if (root != null) out.field("root", root);
    else if (isSet(value)) out.field("invalid", true);
    out.endObject();
    return Response.ok();
  }

  private static boolean isSet(@Nullable String value) {
    return value != null && !value.trim().isEmpty();
  }

  /**
   * @param value the configured value
   * @return the package root, or {@code null} if the value is not set or not a package name.
   */
  static @Nullable String root(@Nullable String value) {
    if (value == null) return null;
    String root = value.trim();
    return isPackageName(root) ? root : null;
  }

  /**
   * @param name the name to check
   * @return {@code true} if the name is Java identifiers separated by dots.
   */
  private static boolean isPackageName(String name) {
    boolean start = true;
    for (int i = 0; i < name.length(); ) {
      int cp = name.codePointAt(i);
      if (cp == '.') {
        if (start) return false;
        start = true;
      } else if (start ? Character.isJavaIdentifierStart(cp) : Character.isJavaIdentifierPart(cp)) {
        start = false;
      } else {
        return false;
      }
      i += Character.charCount(cp);
    }
    return !start;
  }

}
