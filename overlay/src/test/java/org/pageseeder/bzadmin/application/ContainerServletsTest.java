package org.pageseeder.bzadmin.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletContext;
import javax.servlet.ServletRegistration;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.pageseeder.bzadmin.application.ContainerServlets.DefaultServlet;
import org.pageseeder.bzadmin.application.ContainerServlets.Jsp;

/**
 * The facts of the container's servlets, from their registrations
 * ({@code docs/design/security.md#container-servlets}).
 */
final class ContainerServletsTest {

  private static final String JASPER = "org.apache.jasper.servlet.JspServlet";

  /** A servlet registration: name, class, URL patterns and initialization parameters. */
  private static final class Servlet {

    final String name;

    final @Nullable String type;

    final @Nullable List<String> mappings;

    final Map<String, String> parameters = new HashMap<>();

    Servlet(String name, @Nullable String type, @Nullable List<String> mappings) {
      this.name = name;
      this.type = type;
      this.mappings = mappings;
    }

    Servlet param(String name, String value) {
      this.parameters.put(name, value);
      return this;
    }

    ServletRegistration registration() {
      return (ServletRegistration) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ServletRegistration.class},
          (proxy, method, args) -> {
            switch (method.getName()) {
              case "getName": return this.name;
              case "getClassName": return this.type;
              case "getMappings": return this.mappings;
              case "getInitParameter": return this.parameters.get((String) args[0]);
              default: throw new UnsupportedOperationException(method.getName());
            }
          });
    }

  }

  private static ServletContext context(Map<String, String> parameters, Servlet... servlets) {
    Map<String, ServletRegistration> registrations = new LinkedHashMap<>();
    for (Servlet servlet : servlets) registrations.put(servlet.name, servlet.registration());
    return (ServletContext) Proxy.newProxyInstance(ContainerServletsTest.class.getClassLoader(), new Class<?>[]{ServletContext.class},
        (proxy, method, args) -> {
          switch (method.getName()) {
            case "getServletRegistrations": return registrations;
            case "getInitParameter": return parameters.get((String) args[0]);
            default: throw new UnsupportedOperationException(method.getName());
          }
        });
  }

  private static ServletContext context(Servlet... servlets) {
    return context(Map.of(), servlets);
  }

  private static Servlet jettyDefault() {
    return new Servlet("default", ContainerServlets.JETTY_DEFAULT, List.of("/"));
  }

  private static Servlet tomcatDefault() {
    return new Servlet("default", ContainerServlets.TOMCAT_DEFAULT, List.of("/"));
  }

  private static final String BERLIOZ = "org.pageseeder.berlioz.servlet.BerliozServlet";

  @Test
  void findsNoJspServlet() {
    Jsp jsp = ContainerServlets.jsp(context(jettyDefault(), new Servlet("berlioz", BERLIOZ, List.of("*.html"))));
    assertEquals("default", jsp.handler, "The default servlet would serve the JSP files");
    assertEquals("none", jsp.servlet);
    assertFalse(jsp.mapped);
  }

  @Test
  void findsJettyWithoutJspEngine() {
    Jsp jsp = ContainerServlets.jsp(context(new Servlet("jsp", ContainerServlets.JETTY_NO_JSP, ContainerServlets.JSP_EXTENSIONS)));
    assertEquals("disabled", jsp.servlet);
    assertFalse(jsp.mapped);
    assertEquals("no-jsp", jsp.handler);
  }

  @Test
  void findsJetty12WithoutJspEngine() {
    Jsp jsp = ContainerServlets.jsp(context(new Servlet("jsp", ContainerServlets.JETTY_EE8_NO_JSP, List.of("*.jsp"))));
    assertEquals("disabled", jsp.servlet);
    assertFalse(jsp.mapped);
    // Jetty 12's JSP servlet, by class
    assertEquals("active", ContainerServlets.jsp(context(new Servlet("pages", "org.eclipse.jetty.ee8.jsp.JettyJspServlet", List.of()))).servlet);
  }

  @Test
  void readsJetty12AsJetty() {
    Servlet ee8 = new Servlet("default", ContainerServlets.JETTY_EE8_DEFAULT, List.of("/"));
    DefaultServlet defaults = ContainerServlets.defaultServlet(context(ee8));
    assertEquals("jetty", defaults.servlet);
    assertEquals(Boolean.TRUE, defaults.allowed);
    assertEquals(Boolean.FALSE, defaults.writable);
    assertEquals("false", defaults.welcomeServlets);
    // The same context parameters as Jetty 10, such as kickstart's
    Map<String, String> kickstart = Map.of(ContainerServlets.JETTY_CONTEXT_PREFIX + "dirAllowed", "false",
        ContainerServlets.JETTY_CONTEXT_PREFIX + "welcomeServlets", "true");
    DefaultServlet servlet = ContainerServlets.defaultServlet(context(kickstart, ee8.param("dirAllowed", "true")));
    assertEquals(Boolean.FALSE, servlet.allowed);
    assertEquals("true", servlet.welcomeServlets);
  }

  @Test
  void findsAnActiveJspServlet() {
    // By name, by class
    assertEquals("active", ContainerServlets.jsp(context(new Servlet("jsp", "com.example.Jsp", List.of()))).servlet);
    assertEquals("active", ContainerServlets.jsp(context(new Servlet("pages", JASPER, List.of()))).servlet);
    Jsp mapped = ContainerServlets.jsp(context(new Servlet("pages", JASPER, List.of("*.JSPX"))));
    assertEquals("active", mapped.servlet);
    assertTrue(mapped.mapped);
    assertEquals("engine", mapped.handler);
    assertFalse(ContainerServlets.jsp(context(new Servlet("jsp", JASPER, null))).mapped, "null mappings: none");
  }

  @Test
  void doesNotFindAnEngineByItsMapping() {
    Jsp jsp = ContainerServlets.jsp(context(new Servlet("pages", "com.example.Pages", List.of("*.JSPX"))));
    assertEquals("none", jsp.servlet);
    assertFalse(jsp.mapped);
    assertEquals("other", jsp.handler);
  }

  @Test
  void findsBerliozNotFoundServlet() {
    // Kickstart 0.14.8 on Jetty: NotFoundServlet replaces the mappings of the JSP servlet without an engine
    Servlet notFound = new Servlet("NotFound", ContainerServlets.BERLIOZ_NOT_FOUND, ContainerServlets.JSP_EXTENSIONS);
    Jsp jetty = ContainerServlets.jsp(context(jettyDefault(), new Servlet("jsp", ContainerServlets.JETTY_NO_JSP, List.of()), notFound));
    assertEquals("disabled", jetty.servlet);
    assertFalse(jetty.mapped);
    assertEquals("not-found", jetty.handler);
    // On Tomcat: Jasper is left without URL patterns
    Jsp tomcat = ContainerServlets.jsp(context(tomcatDefault(), new Servlet("jsp", JASPER, List.of()), notFound));
    assertEquals("active", tomcat.servlet);
    assertFalse(tomcat.mapped);
    assertEquals("not-found", tomcat.handler);
    // Even when named jsp
    assertEquals("none", ContainerServlets.jsp(context(new Servlet("jsp", ContainerServlets.BERLIOZ_NOT_FOUND, List.of("*.jsp")))).servlet);
  }

  @Test
  void reportsTheMostExposedHandler() {
    // NotFoundServlet for *.jsp only: Jetty's JSP engine keeps the other extensions
    Servlet notFound = new Servlet("NotFound", ContainerServlets.BERLIOZ_NOT_FOUND, List.of("*.jsp"));
    Servlet engine = new Servlet("jsp", "org.eclipse.jetty.jsp.JettyJspServlet", List.of("*.jspf", "*.jspx"));
    assertEquals("engine", ContainerServlets.jsp(context(jettyDefault(), notFound, engine)).handler);
    // Tomcat's conf/web.xml maps *.jsp and *.jspx only: the default servlet handles *.jspf
    Servlet jasper = new Servlet("jsp", JASPER, List.of("*.jsp", "*.jspx"));
    assertEquals("engine", ContainerServlets.jsp(context(tomcatDefault(), jasper)).handler);
    assertEquals("default", ContainerServlets.jsp(context(tomcatDefault(), notFound)).handler);
    // Without a servlet mapped to "/", the container answers 404
    assertEquals("not-found", ContainerServlets.jsp(context(notFound)).handler);
    assertEquals("none", ContainerServlets.jsp(context(new Servlet("berlioz", BERLIOZ, List.of("*.html")))).handler);
    // The default servlet mapped to a JSP extension
    assertEquals("default", ContainerServlets.jsp(context(new Servlet("static", ContainerServlets.TOMCAT_DEFAULT, List.of("*.jsp")))).handler);
    // Another servlet mapped to "/" handles the rest
    assertEquals("default", ContainerServlets.jsp(context(new Servlet("berlioz", BERLIOZ, List.of("/")))).handler);
  }

  @Test
  void reportsTheMostActiveJspServlet() {
    Servlet disabled = new Servlet("jsp", ContainerServlets.JETTY_NO_JSP, List.of("*.jsp"));
    Servlet unmapped = new Servlet("jasper", JASPER, List.of());
    Servlet mapped = new Servlet("pages", JASPER, List.of("*.jsp"));
    Jsp jsp = ContainerServlets.jsp(context(mapped, unmapped, disabled));
    assertEquals("active", jsp.servlet);
    assertTrue(jsp.mapped);
    jsp = ContainerServlets.jsp(context(disabled, unmapped));
    assertEquals("active", jsp.servlet);
    assertFalse(jsp.mapped);
  }

  @Test
  void readsJettyDefaults() {
    DefaultServlet servlet = ContainerServlets.defaultServlet(context(jettyDefault()));
    assertEquals("jetty", servlet.servlet);
    assertEquals(Boolean.TRUE, servlet.allowed, "dirAllowed is true by default");
    assertEquals(Boolean.FALSE, servlet.writable, "No PUT or DELETE");
    assertEquals("false", servlet.welcomeServlets);
    assertEquals(Boolean.FALSE, servlet.redirectWelcome);
  }

  @Test
  void readsJettyParameters() {
    DefaultServlet servlet = ContainerServlets.defaultServlet(context(jettyDefault()
        .param("dirAllowed", "false").param("welcomeServlets", "exact").param("redirectWelcome", "yes")));
    assertEquals(Boolean.FALSE, servlet.allowed);
    assertEquals("exact", servlet.welcomeServlets);
    assertEquals(Boolean.TRUE, servlet.redirectWelcome);
    assertEquals("true", ContainerServlets.defaultServlet(context(jettyDefault().param("welcomeServlets", "TRUE"))).welcomeServlets);
  }

  @Test
  void prefersJettyContextParameters() {
    Map<String, String> parameters = Map.of(ContainerServlets.JETTY_CONTEXT_PREFIX + "dirAllowed", "false",
        ContainerServlets.JETTY_CONTEXT_PREFIX + "welcomeServlets", "true");
    DefaultServlet servlet = ContainerServlets.defaultServlet(context(parameters, jettyDefault().param("dirAllowed", "true")));
    assertEquals(Boolean.FALSE, servlet.allowed);
    assertEquals("true", servlet.welcomeServlets);
  }

  @ParameterizedTest
  @CsvSource({"true,true", "True,true", "yes,true", "Y,true", "1,true", "false,false", "no,false", "0,false", "off,false", "'',true"})
  void readsBooleansAsJetty(String value, boolean expected) {
    assertEquals(expected, ContainerServlets.jettyBoolean(value, true), value);
  }

  @Test
  void readsTomcatParameters() {
    DefaultServlet defaults = ContainerServlets.defaultServlet(context(tomcatDefault()));
    assertEquals("tomcat", defaults.servlet);
    assertEquals(Boolean.FALSE, defaults.allowed, "listings is false by default");
    assertEquals(Boolean.FALSE, defaults.writable, "readonly is true by default");
    assertNull(defaults.welcomeServlets, "Jetty only");
    assertNull(defaults.redirectWelcome, "Jetty only");
    DefaultServlet open = ContainerServlets.defaultServlet(context(tomcatDefault().param("listings", "TRUE").param("readonly", "false")));
    assertEquals(Boolean.TRUE, open.allowed);
    assertEquals(Boolean.TRUE, open.writable);
    // As Boolean.parseBoolean: anything but "true" is false
    DefaultServlet yes = ContainerServlets.defaultServlet(context(tomcatDefault().param("listings", "yes").param("readonly", "yes")));
    assertEquals(Boolean.FALSE, yes.allowed);
    assertEquals(Boolean.TRUE, yes.writable);
    assertEquals(Boolean.FALSE, ContainerServlets.defaultServlet(context(tomcatDefault().param("readonly", "true"))).writable);
  }

  @Test
  void ignoresTheOtherContainersParameters() {
    // Jetty's context parameter does not apply to Tomcat
    Map<String, String> parameters = Map.of(ContainerServlets.JETTY_CONTEXT_PREFIX + "dirAllowed", "true");
    assertEquals(Boolean.FALSE, ContainerServlets.defaultServlet(context(parameters, tomcatDefault())).allowed);
  }

  @Test
  void leavesAnUnknownDefaultServletUnknown() {
    DefaultServlet servlet = ContainerServlets.defaultServlet(context(
        new Servlet("default", "org.apache.catalina.servlets.WebdavServlet", List.of("/")).param("listings", "true")));
    assertEquals("other", servlet.servlet);
    assertNull(servlet.allowed);
    assertNull(servlet.writable);
    assertNull(servlet.welcomeServlets);
  }

  @Test
  void findsNoDefaultServlet() {
    // Named default, but not mapped to "/"
    DefaultServlet servlet = ContainerServlets.defaultServlet(context(new Servlet("default", ContainerServlets.JETTY_DEFAULT, List.of("/static/*"))));
    assertEquals("none", servlet.servlet);
    assertNull(servlet.allowed);
  }

  @Test
  void failsWithoutRegistrations() {
    ServletContext context = (ServletContext) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ServletContext.class},
        (proxy, method, args) -> {
          throw new UnsupportedOperationException(method.getName());
        });
    assertThrows(UnsupportedOperationException.class, () -> ContainerServlets.jsp(context));
    assertThrows(UnsupportedOperationException.class, () -> ContainerServlets.defaultServlet(context));
  }

  @ParameterizedTest
  @CsvSource({"jetty/10.0.26,jetty", "Jetty/12.0.1,jetty", "Apache Tomcat/9.0.124,tomcat", "WildFly Full 26,other"})
  void identifiesTheContainer(String serverInfo, String expected) {
    assertEquals(expected, ContainerServlets.container(serverInfo));
  }

  @Test
  void identifiesNoContainer() {
    assertEquals("other", ContainerServlets.container(null));
  }

  /** The servlet context of a Jetty with the defaults of its webdefault.xml. */
  static ServletContext jetty() {
    return context(jettyDefault().param("dirAllowed", "true").param("welcomeServlets", "false").param("redirectWelcome", "false"),
        new Servlet("jsp", ContainerServlets.JETTY_NO_JSP, List.of("*.jsp", "*.jspx")));
  }

  /** The servlet context of a Tomcat with an active JSP servlet. */
  static ServletContext tomcat() {
    return context(tomcatDefault().param("listings", "false"), new Servlet("jsp", JASPER, List.of("*.jsp", "*.jspx")));
  }

}
