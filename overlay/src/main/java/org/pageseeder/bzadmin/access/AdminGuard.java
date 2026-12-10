package org.pageseeder.bzadmin.access;

import javax.servlet.ServletContext;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.OutputWriter.ContextOption;

/**
 * The check of the verdict of {@link AdminFilter} by the generators of the admin services, at the
 * start of their {@code generate} (and {@code getETag} for cacheable ones):
 *
 * <pre>{@code
 * if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
 * }</pre>
 *
 * <p>It holds no rule, so it cannot drift from the filter: when the filter is missing, mapped to
 * other URLs or ordered before the host's authentication, the requests are denied.
 *
 * <p>It also applies the ceiling of {@link AccessCeiling#PROPERTY} in effect when the generator
 * runs, which covers dispatches the filter did not see, a reload since the filter, and requests
 * that the filter processed before Berlioz was set up. A generator denied by an {@code off}
 * ceiling responds 404, so that it does not reveal the admin services.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 */
public final class AdminGuard {

  private AdminGuard() {
  }

  /**
   * @param req        The request.
   * @param permission The permission the generator requires.
   * @return whether the filter allowed the request with that permission.
   */
  public static boolean allows(Request req, AdminPermission permission) {
    Object verdict = req.getAttribute(AdminVerdict.ATTRIBUTE);
    if (!(verdict instanceof AdminVerdict && ((AdminVerdict) verdict).allows(permission))) return false;
    AccessCeiling.Setting ceiling = AccessCeiling.current();
    return ceiling == null || ceiling.ceiling().permits(permission);
  }

  /**
   * The ceiling that removes a permission the host granted, so that pages can give it as the reason
   * an operation is disabled.
   *
   * @param req        The request.
   * @param permission The permission.
   * @return the ceiling, or {@code null} when the host did not grant the permission or the ceiling
   *   keeps it.
   */
  public static @Nullable AccessCeiling limiting(Request req, AdminPermission permission) {
    Object verdict = req.getAttribute(AdminVerdict.ATTRIBUTE);
    if (!(verdict instanceof AdminVerdict && ((AdminVerdict) verdict).granted().has(permission))) return null;
    AccessCeiling.Setting ceiling = AccessCeiling.current();
    return ceiling != null && !ceiling.ceiling().permits(permission) ? ceiling.ceiling() : null;
  }

  /**
   * The servlet context of a request that the filter allowed, for the generators that report the
   * deployment, such as the filters registered by the host. Check {@link #allows} first.
   *
   * @param req The request.
   * @return the servlet context, or {@code null} without a verdict of the filter.
   */
  public static @Nullable ServletContext context(Request req) {
    Object verdict = req.getAttribute(AdminVerdict.ATTRIBUTE);
    return verdict instanceof AdminVerdict ? ((AdminVerdict) verdict).context() : null;
  }

  /**
   * Whether the container applied the forwarded client address of a request that the filter
   * allowed, for the Security view. Check {@link #allows} first.
   *
   * @param req The request.
   * @return what the request shows of its forwarding, or {@code null} without a verdict of the filter.
   */
  public static @Nullable ClientForwarding forwarding(Request req) {
    Object verdict = req.getAttribute(AdminVerdict.ATTRIBUTE);
    return verdict instanceof AdminVerdict ? ((AdminVerdict) verdict).forwarding() : null;
  }

  /**
   * @return the response of a denied XML generator, which writes nothing: 403.
   */
  public static Response denied() {
    return Response.status(ContentStatus.FORBIDDEN);
  }

  /**
   * @param req The request.
   * @return the response of a denied XML generator, which writes nothing: 404 when the ceiling is
   *   {@code off}, 403 otherwise.
   */
  public static Response denied(Request req) {
    AccessCeiling.Setting ceiling = AccessCeiling.current();
    boolean off = ceiling != null && ceiling.ceiling() == AccessCeiling.OFF;
    return Response.status(off ? ContentStatus.NOT_FOUND : ContentStatus.FORBIDDEN);
  }

  /**
   * Writes the output of a denied generator: nothing in XML, an empty object in JSON (Berlioz
   * fails on a generator that writes no JSON value).
   *
   * @param req The request.
   * @param out The output of the generator.
   * @return the response of a denied generator: 404 when the ceiling is {@code off}, 403 otherwise.
   */
  public static Response denied(Request req, OutputWriter out) {
    out.startObject("denied", ContextOption.JSON_ONLY);
    out.endObject();
    return denied(req);
  }

  /**
   * Writes the output of a denied generator: nothing in XML, an empty object in JSON (Berlioz
   * fails on a generator that writes no JSON value).
   *
   * @param out The output of the generator.
   * @return the response of a denied generator: 403.
   * @see #denied(Request, OutputWriter)
   */
  public static Response denied(OutputWriter out) {
    out.startObject("denied", ContextOption.JSON_ONLY);
    out.endObject();
    return denied();
  }

}
