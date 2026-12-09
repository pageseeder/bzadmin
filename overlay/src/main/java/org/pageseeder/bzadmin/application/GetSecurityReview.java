package org.pageseeder.bzadmin.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.servlet.ServletContext;
import javax.servlet.SessionCookieConfig;
import javax.servlet.SessionTrackingMode;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.error.DetailLevel;
import org.pageseeder.berlioz.output.OutputWriter;
import org.pageseeder.berlioz.output.OutputWriter.ContextOption;
import org.pageseeder.berlioz.security.ControlNetwork;
import org.pageseeder.bzadmin.access.AccessCeiling;
import org.pageseeder.bzadmin.access.AdminFilter;
import org.pageseeder.bzadmin.access.AdminGuard;
import org.pageseeder.bzadmin.access.AdminPermission;
import org.pageseeder.bzadmin.access.GetAdminLogin;
import org.pageseeder.bzadmin.access.InstallationCheck;
import org.pageseeder.bzadmin.berlioz.BerliozMappings;
import org.pageseeder.bzadmin.application.SecurityChecks.Check;
import org.pageseeder.bzadmin.application.SecurityChecks.Environment;
import org.pageseeder.bzadmin.application.SecurityChecks.Hint;

/**
 * The checks of the Security view of the Application page ({@code docs/design/security.md}): what
 * the application can observe of its own deployment, each with the result {@code attention},
 * {@code observed} or {@code verify}.
 *
 * <p>It only reads settings and the servlet context: it changes nothing, sends no request, opens no
 * file and does not create a session. It never writes a password, hash, key or user name. A check
 * whose source is not available is left out.
 *
 * <pre>{@code
 * <security-review environment="production" environment-source="configured">
 *   <check id="control-network" result="attention" value="lan"/>
 * </security-review>
 * }</pre>
 *
 * @author Christophe Lauret
 * @version 0.14.2
 * @since 0.14.2
 */
public final class GetSecurityReview implements Generator {

  @Override
  public Response generate(Request req, OutputWriter out) {
    if (!AdminGuard.allows(req, AdminPermission.VIEW)) return AdminGuard.denied(req, out);
    Hint hint = SecurityChecks.hint(GlobalSettings.get(SecurityChecks.ENVIRONMENT));
    Environment env = hint.environment;
    List<Check> checks = new ArrayList<>();
    checks.add(SecurityChecks.environment(hint));
    AccessCeiling.Setting ceiling = AccessCeiling.current();
    if (ceiling != null) checks.add(SecurityChecks.accessCeiling(ceiling.ceiling().value(), ceiling.source().value()));
    @Nullable ServletContext context = AdminGuard.context(req);
    if (context != null) adminMappings(context, checks);
    checks.add(fallbackLogin(env));
    checks.add(SecurityChecks.configurationLoad(GlobalSettings.getLoadDiagnostics().status()));
    checks.add(SecurityChecks.controlNetwork(ControlNetwork.parse(GlobalSettings.get(BerliozOption.CONTROL_NETWORK))
        .name().toLowerCase(Locale.ROOT), env));
    checks.add(SecurityChecks.controlKey(!GlobalSettings.get(BerliozOption.CONTROL_KEY).trim().isEmpty()));
    checks.add(SecurityChecks.errorDetail(DetailLevel.parse(GlobalSettings.get(BerliozOption.ERROR_DETAIL))
        .name().toLowerCase(Locale.ROOT), env));
    checks.add(SecurityChecks.profiling(GlobalSettings.has(BerliozOption.PROFILE), env));
    if (context != null) sessions(context, env, checks);
    if (context != null) containerServlets(context, checks);
    checks.add(SecurityChecks.containerConfiguration(ContainerServlets.container(req.getEnvironment().getServerInfo())));
    checks.add(SecurityChecks.transport("https".equalsIgnoreCase(req.getLocation().scheme())));
    write(hint, checks, out);
    return Response.ok();
  }

  private static void adminMappings(ServletContext context, List<Check> checks) {
    try {
      Set<String> mappings = BerliozMappings.of(context);
      String berlioz = mappings.contains(BerliozMappings.HTML_EXTENSION) ? "extension"
          : mappings.contains(BerliozMappings.HTML_PREFIX) ? "prefix" : "none";
      checks.add(SecurityChecks.adminMappings(berlioz, !InstallationCheck.servletProblems(context).isEmpty(),
          InstallationCheck.isFilterDeclared(context), InstallationCheck.uncoveredRoots(context),
          InstallationCheck.isMappedByServletName(context)));
    } catch (RuntimeException ex) {
      // A container that does not report its registrations: left out
    }
  }

  private static Check fallbackLogin(Environment env) {
    String status = GetAdminLogin.status(GlobalSettings.get(AdminFilter.USERNAME), GlobalSettings.get(AdminFilter.PASSWORD));
    // As the filter: the option applies with a plain password only
    boolean localProxy = "plain".equals(status) && "true".equals(GlobalSettings.get(AdminFilter.LOCAL_PROXY));
    return SecurityChecks.fallbackLogin(status, localProxy, env);
  }

  /**
   * The session settings of the context, without creating a session. Each is left out when the
   * container does not implement the method (Servlet 4.0 for the timeout).
   */
  @SuppressWarnings("java:S1181") // AbstractMethodError: a container implementing an earlier Servlet API
  private static void sessions(ServletContext context, Environment env, List<Check> checks) {
    try {
      List<String> modes = new ArrayList<>();
      for (SessionTrackingMode mode : context.getEffectiveSessionTrackingModes()) modes.add(mode.name());
      modes.sort(null);
      checks.add(SecurityChecks.sessionTracking(modes, env));
    } catch (RuntimeException | LinkageError ex) {
      // Not available
    }
    try {
      SessionCookieConfig cookie = context.getSessionCookieConfig();
      checks.add(SecurityChecks.sessionCookie(cookie.isSecure(), cookie.isHttpOnly(), cookie.getName()));
    } catch (RuntimeException | LinkageError ex) {
      // Not available
    }
    try {
      checks.add(SecurityChecks.sessionTimeout(context.getSessionTimeout()));
    } catch (RuntimeException | LinkageError ex) {
      // Not available
    }
  }

  /**
   * The servlets that the container's default descriptor adds: left out when the container does not
   * report its registrations.
   */
  private static void containerServlets(ServletContext context, List<Check> checks) {
    try {
      ContainerServlets.Jsp jsp = ContainerServlets.jsp(context);
      ContainerServlets.DefaultServlet servlet = ContainerServlets.defaultServlet(context);
      checks.add(SecurityChecks.jspServlet(jsp.servlet, jsp.mapped));
      checks.add(SecurityChecks.directoryListing(servlet.servlet, servlet.allowed));
      checks.add(SecurityChecks.defaultServletWrites(servlet.servlet, servlet.writable));
    } catch (RuntimeException ex) {
      // Not available
    }
  }

  @SuppressWarnings("unchecked") // The facts are strings, booleans, integers or lists of strings
  private static void field(OutputWriter out, String name, Object value) {
    if (value instanceof Boolean) out.field(name, ((Boolean) value).booleanValue());
    else if (value instanceof Integer) out.field(name, ((Integer) value).longValue());
    else if (value instanceof List) out.field(name, (List<String>) value);
    else out.field(name, value.toString());
  }

  private static void write(Hint hint, List<Check> checks, OutputWriter out) {
    out.startObject("security-review");
    if (hint.environment != Environment.UNSET) out.field("environment", hint.environment.value());
    out.field("environment-source", hint.source);
    out.startArray("checks", ContextOption.JSON_ONLY);
    for (Check check : checks) {
      out.startObject("check");
      out.field("id", check.id);
      out.field("result", check.result.value());
      for (Map.Entry<String, Object> fact : check.facts.entrySet()) {
        field(out, fact.getKey(), fact.getValue());
      }
      out.endObject();
    }
    out.endArray();
    out.endObject();
  }

}
