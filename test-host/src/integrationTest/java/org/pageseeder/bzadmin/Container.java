package org.pageseeder.bzadmin;

import java.io.IOException;
import java.net.URL;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;

/**
 * The embedded servlet container that runs a packaged test host: Jetty 12 EE 8 by default, or the one
 * that the system property {@code bzadmin.container} names ({@code jetty10}, {@code jetty12} or
 * {@code tomcat9}, set by {@code -PtestContainer}).
 */
interface Container extends AutoCloseable {

  /** The name of the container that runs the test hosts. */
  String NAME = System.getProperty("bzadmin.container", "jetty12");

  /**
   * The settings of a test host.
   */
  final class Settings {

    final Path war;

    final String contextPath;

    /** The web descriptor, replacing the one of the WAR. */
    final URL descriptor;

    /** Whether {@code BerliozSource} is served without control authorization (see {@code web-override.xml}). */
    final boolean sourceWithoutControl;

    /** Whether the container also has an HTTPS connector, and the users of {@code realm.properties}. */
    final boolean tls;

    /** Whether the container applies the forwarded scheme, host and client of a TLS-terminating proxy. */
    final boolean proxied;

    /** The keystore of the HTTPS connector, when {@link #tls}. */
    final @Nullable Path keystore;

    final String keystorePassword;

    Settings(Path war, String contextPath, URL descriptor, boolean sourceWithoutControl, boolean tls, boolean proxied,
        @Nullable Path keystore, String keystorePassword) {
      this.war = war;
      this.contextPath = contextPath;
      this.descriptor = descriptor;
      this.sourceWithoutControl = sourceWithoutControl;
      this.tls = tls;
      this.proxied = proxied;
      this.keystore = keystore;
      this.keystorePassword = keystorePassword;
    }

  }

  /**
   * Starts a test host on free local ports, in the container that {@link #NAME} names.
   */
  static Container start(Settings settings) throws Exception {
    switch (NAME) {
      case "jetty10":
        return JettyContainer.start(settings);
      case "jetty12":
        // In the jetty12 source set, compiled for Java 17 and only on the classpath of the tests on Jetty 12
        try {
          return (Container) Class.forName("org.pageseeder.bzadmin.JettyContainer12")
              .getDeclaredMethod("start", Settings.class).invoke(null, settings);
        } catch (java.lang.reflect.InvocationTargetException ex) {
          if (ex.getCause() instanceof Exception) throw (Exception) ex.getCause();
          throw ex;
        }
      case "tomcat9":
        return TomcatContainer.start(settings);
      default:
        throw new IllegalStateException("Unknown test container: " + NAME);
    }
  }

  /**
   * @return whether the test hosts run on Tomcat.
   */
  static boolean tomcat() {
    return NAME.startsWith("tomcat");
  }

  /**
   * @return the start of the container's server information, as Berlioz reports it.
   */
  static String product() {
    return tomcat() ? "Apache Tomcat/9." : "jetty/" + NAME.substring("jetty".length()) + ".";
  }

  /**
   * @return the component that the thread origin of a request thread names.
   */
  static String requestThreadComponent() {
    return tomcat() ? "Tomcat" : "Jetty";
  }

  /**
   * @return the port of the plain HTTP connector.
   */
  int port();

  /**
   * @return the port of the HTTPS connector, or -1 without one.
   */
  int securePort();

  /**
   * @return the WEB-INF folder of the deployed web application.
   */
  Path webInf() throws IOException;

}
