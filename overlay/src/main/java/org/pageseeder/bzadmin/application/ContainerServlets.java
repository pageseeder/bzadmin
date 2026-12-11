package org.pageseeder.bzadmin.application;

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import javax.servlet.ServletContext;
import javax.servlet.ServletRegistration;

import org.jspecify.annotations.Nullable;

/**
 * The facts of the servlets that the container's default descriptor adds to the application (Jetty's
 * {@code webdefault.xml}, Tomcat's {@code conf/web.xml}), with the host's {@code web.xml} merged into
 * them: the JSP servlet, the servlets that handle the JSP extensions and the default servlet
 * ({@code docs/design/security.md#container-servlets}).
 *
 * <p>It reads servlet registrations and initialization parameters only, and derives booleans and
 * fixed values from them: no parameter value, class name or URL pattern leaves this class.
 *
 * @author Christophe Lauret
 * @version 0.14.2
 * @since 0.14.2
 */
final class ContainerServlets {

  /** Jetty's default servlet (Jetty 9.4 and 10). */
  static final String JETTY_DEFAULT = "org.eclipse.jetty.servlet.DefaultServlet";

  /** Jetty's default servlet in Jetty 12's EE 8 environment: the same parameters and defaults. */
  static final String JETTY_EE8_DEFAULT = "org.eclipse.jetty.ee8.servlet.DefaultServlet";

  /** Tomcat's default servlet (Tomcat 8.5 and 9). */
  static final String TOMCAT_DEFAULT = "org.apache.catalina.servlets.DefaultServlet";

  /** The servlet that Jetty registers in place of its JSP servlet without a JSP engine. */
  static final String JETTY_NO_JSP = "org.eclipse.jetty.servlet.NoJspServlet";

  /** The same, in Jetty 12's EE 8 environment. */
  static final String JETTY_EE8_NO_JSP = "org.eclipse.jetty.ee8.servlet.NoJspServlet";

  /** The JSP servlets of Tomcat (Jasper) and Jetty, including Jetty 12's EE 8 environment. */
  private static final String[] JSP_CLASSES = {"org.apache.jasper.servlet.JspServlet", "org.eclipse.jetty.jsp.JettyJspServlet",
      "org.eclipse.jetty.ee8.jsp.JettyJspServlet"};

  /**
   * Berlioz's servlet that answers every request with 404 (Berlioz 0.14.8 and later), which Kickstart's
   * web fragment maps to the JSP extensions: matched by class name, so that no Berlioz version is required.
   */
  static final String BERLIOZ_NOT_FOUND = "org.pageseeder.berlioz.servlet.NotFoundServlet";

  /**
   * The JSP extensions, as Jetty's default descriptor and Berlioz Kickstart map them: extension
   * mappings are case-sensitive. Tomcat's {@code conf/web.xml} maps the first and third only.
   */
  static final List<String> JSP_EXTENSIONS = List.of("*.jsp", "*.jspf", "*.jspx", "*.xsp", "*.JSP", "*.JSPF", "*.JSPX", "*.XSP");

  /** The container name for any other container, and the handler of a JSP extension by another servlet. */
  private static final String OTHER = "other";

  /** The handler of a JSP extension by the servlet mapped to {@code /}. */
  private static final String DEFAULT = "default";

  /** The state of a JSP servlet that is registered. */
  private static final String ACTIVE = "active";

  /**
   * What handles a JSP extension, the most exposed first: a JSP engine, the servlet mapped to
   * {@code /} (Jetty's and Tomcat's serve the file's source), another servlet, Jetty's servlet without
   * a JSP engine (500), Berlioz's {@code NotFoundServlet} (404), or nothing (the container answers 404).
   */
  static final List<String> HANDLERS = List.of("engine", DEFAULT, OTHER, "no-jsp", "not-found", "none");

  /** The prefix of the context parameters of Jetty's default servlet, which take precedence over its own. */
  static final String JETTY_CONTEXT_PREFIX = "org.eclipse.jetty.servlet.Default.";

  /** The container name for Jetty. */
  private static final String JETTY = "jetty";

  /** The container name for Tomcat. */
  private static final String TOMCAT = "tomcat";

  private ContainerServlets() {
  }

  /** The JSP servlet of the application. */
  static final class Jsp {

    /** {@code active}, {@code disabled} or {@code none}. */
    final String servlet;

    /** Whether an active JSP servlet has URL patterns. */
    final boolean mapped;

    /** The most exposed handler of the JSP extensions, one of {@link ContainerServlets#HANDLERS}. */
    final String handler;

    Jsp(String servlet, boolean mapped, String handler) {
      this.servlet = servlet;
      this.mapped = mapped;
      this.handler = handler;
    }

  }

  /** The default servlet of the application: the servlet mapped to {@code /}. */
  static final class DefaultServlet {

    /** {@code jetty}, {@code tomcat}, {@code other} or {@code none}. */
    final String servlet;

    /** Whether it lists directories; {@code null} when unknown. */
    final @Nullable Boolean allowed;

    /** Whether it accepts {@code PUT} and {@code DELETE}; {@code null} when unknown. */
    final @Nullable Boolean writable;

    /** Jetty's {@code welcomeServlets}: {@code true}, {@code false} or {@code exact}; Jetty only. */
    final @Nullable String welcomeServlets;

    /** Jetty's {@code redirectWelcome}; Jetty only. */
    final @Nullable Boolean redirectWelcome;

    private DefaultServlet(String servlet, @Nullable Boolean allowed, @Nullable Boolean writable,
        @Nullable String welcomeServlets, @Nullable Boolean redirectWelcome) {
      this.servlet = servlet;
      this.allowed = allowed;
      this.writable = writable;
      this.welcomeServlets = welcomeServlets;
      this.redirectWelcome = redirectWelcome;
    }

  }

  /**
   * @param context The servlet context.
   * @return the most active JSP servlet, active and mapped first, and the most exposed handler of the JSP extensions.
   *
   * @throws RuntimeException When the container does not report its registrations.
   */
  static Jsp jsp(ServletContext context) {
    Collection<? extends ServletRegistration> servlets = context.getServletRegistrations().values();
    String servlet = "none";
    boolean mapped = false;
    boolean root = false;
    for (ServletRegistration registration : servlets) {
      String type = registration.getClassName();
      Collection<String> patterns = mappings(registration);
      if (patterns.contains("/")) root = true;
      if (isEngine(registration.getName(), type)) {
        if (!ACTIVE.equals(servlet) || !patterns.isEmpty()) mapped = !patterns.isEmpty();
        servlet = ACTIVE;
      } else if (isNoJsp(type) && "none".equals(servlet)) {
        servlet = "disabled";
      }
    }
    // The container keeps one servlet for each pattern: a mapping in web.xml or a fragment replaces
    // the default descriptor's
    String handler = HANDLERS.get(HANDLERS.size() - 1);
    for (String extension : JSP_EXTENSIONS) {
      String found = handler(owner(servlets, extension), root);
      if (HANDLERS.indexOf(found) < HANDLERS.indexOf(handler)) handler = found;
    }
    return new Jsp(servlet, ACTIVE.equals(servlet) && mapped, handler);
  }

  /**
   * @return the servlet mapped to the extension, if any.
   */
  private static @Nullable ServletRegistration owner(Collection<? extends ServletRegistration> servlets, String extension) {
    for (ServletRegistration servlet : servlets) {
      if (mappings(servlet).contains(extension)) return servlet;
    }
    return null;
  }

  /**
   * @param servlet The servlet mapped to a JSP extension, if any.
   * @param root    Whether a servlet is mapped to {@code /}: it handles the extensions that no servlet is mapped to.
   */
  private static String handler(@Nullable ServletRegistration servlet, boolean root) {
    if (servlet == null) return root ? DEFAULT : "none";
    String type = servlet.getClassName();
    if (isNoJsp(type)) return "no-jsp";
    if (BERLIOZ_NOT_FOUND.equals(type)) return "not-found";
    if (isEngine(servlet.getName(), type)) return "engine";
    if (mappings(servlet).contains("/") || isDefault(type)) return DEFAULT;
    return OTHER;
  }

  /**
   * @param context The servlet context.
   * @return the default servlet and the settings that its class says how to read.
   *
   * @throws RuntimeException When the container does not report its registrations.
   */
  static DefaultServlet defaultServlet(ServletContext context) {
    for (ServletRegistration servlet : context.getServletRegistrations().values()) {
      if (!mappings(servlet).contains("/")) continue;
      String type = servlet.getClassName();
      if (JETTY_DEFAULT.equals(type) || JETTY_EE8_DEFAULT.equals(type)) {
        boolean allowed = jettyBoolean(jetty(context, servlet, "dirAllowed"), true);
        String welcome = jetty(context, servlet, "welcomeServlets");
        String welcomeServlets = "exact".equals(welcome) ? "exact" : Boolean.toString(jettyBoolean(welcome, false));
        boolean redirect = jettyBoolean(jetty(context, servlet, "redirectWelcome"), false);
        // Jetty's default servlet does not handle PUT or DELETE
        return new DefaultServlet(JETTY, allowed, false, welcomeServlets, redirect);
      }
      if (TOMCAT_DEFAULT.equals(type)) {
        String listings = servlet.getInitParameter("listings");
        String readonly = servlet.getInitParameter("readonly");
        return new DefaultServlet(TOMCAT, Boolean.parseBoolean(listings), readonly != null && !Boolean.parseBoolean(readonly),
            null, null);
      }
      return new DefaultServlet(OTHER, null, null, null, null);
    }
    return new DefaultServlet("none", null, null, null, null);
  }

  /**
   * @param serverInfo The server information that Berlioz reports, if any.
   * @return {@code jetty}, {@code tomcat} or {@code other}.
   */
  static String container(@Nullable String serverInfo) {
    if (serverInfo == null) return OTHER;
    String info = serverInfo.toLowerCase(Locale.ROOT);
    if (info.startsWith(JETTY)) return JETTY;
    if (info.contains(TOMCAT)) return TOMCAT;
    return OTHER;
  }

  /**
   * @return whether the servlet is a JSP engine: named {@code jsp} or of a JSP servlet's class, but
   *     neither Jetty's servlet without an engine nor Berlioz's {@code NotFoundServlet}. Not by its
   *     URL patterns: a servlet mapped to {@code *.jsp} is not an engine.
   */
  private static boolean isEngine(@Nullable String name, @Nullable String type) {
    if (isNoJsp(type) || BERLIOZ_NOT_FOUND.equals(type)) return false;
    if ("jsp".equals(name)) return true;
    for (String jsp : JSP_CLASSES) {
      if (jsp.equals(type)) return true;
    }
    return false;
  }

  private static boolean isDefault(@Nullable String type) {
    return JETTY_DEFAULT.equals(type) || JETTY_EE8_DEFAULT.equals(type) || TOMCAT_DEFAULT.equals(type);
  }

  private static boolean isNoJsp(@Nullable String type) {
    return JETTY_NO_JSP.equals(type) || JETTY_EE8_NO_JSP.equals(type);
  }

  /**
   * @return the URL patterns of the servlet: some containers return {@code null} rather than none.
   */
  private static Collection<String> mappings(ServletRegistration servlet) {
    Collection<String> patterns = servlet.getMappings();
    return patterns != null ? patterns : List.of();
  }

  /**
   * @return a parameter of Jetty's default servlet as Jetty reads it: the context parameter first.
   */
  private static @Nullable String jetty(ServletContext context, ServletRegistration servlet, String name) {
    String value = context.getInitParameter(JETTY_CONTEXT_PREFIX + name);
    return value != null ? value : servlet.getInitParameter(name);
  }

  /**
   * @return a boolean as Jetty's default servlet reads it: {@code t}, {@code y} or {@code 1} first.
   */
  static boolean jettyBoolean(@Nullable String value, boolean defaultValue) {
    if (value == null || value.isEmpty()) return defaultValue;
    char c = value.charAt(0);
    return c == 't' || c == 'T' || c == 'y' || c == 'Y' || c == '1';
  }

}
