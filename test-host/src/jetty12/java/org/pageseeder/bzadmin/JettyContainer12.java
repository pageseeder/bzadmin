package org.pageseeder.bzadmin;

import java.io.IOException;
import java.nio.file.Path;

import org.eclipse.jetty.ee8.plus.webapp.EnvConfiguration;
import org.eclipse.jetty.ee8.plus.webapp.PlusConfiguration;
import org.eclipse.jetty.ee8.webapp.WebAppContext;
import org.eclipse.jetty.security.HashLoginService;
import org.eclipse.jetty.server.ForwardedRequestCustomizer;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.SecureRequestCustomizer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.SslConnectionFactory;
import org.eclipse.jetty.server.handler.EagerContentHandler;
import org.eclipse.jetty.util.resource.ResourceFactory;
import org.eclipse.jetty.util.ssl.SslContextFactory;

import org.jspecify.annotations.Nullable;

/**
 * A test host in the EE 8 environment of an embedded Jetty 12, the reference container, set up as
 * {@link JettyContainer} sets up Jetty 10.
 *
 * <p>Compiled for Java 17, as Jetty 12 is, in a source set of its own: {@link Container#start} loads it by name.
 */
final class JettyContainer12 implements Container {

  private final Server server;

  private final WebAppContext webapp;

  private final ServerConnector connector;

  private final @Nullable ServerConnector secure;

  private JettyContainer12(Server server, WebAppContext webapp, ServerConnector connector, @Nullable ServerConnector secure) {
    this.server = server;
    this.webapp = webapp;
    this.connector = connector;
    this.secure = secure;
  }

  static JettyContainer12 start(Settings settings) throws Exception {
    Server server = new Server();
    HttpConfiguration http = new HttpConfiguration();
    // A TLS-terminating proxy: the container applies the forwarded scheme and host
    if (settings.proxied) http.addCustomizer(new ForwardedRequestCustomizer());
    ServerConnector connector = new ServerConnector(server, new HttpConnectionFactory(http));
    connector.setHost("127.0.0.1");
    connector.setPort(0);
    server.addConnector(connector);
    ServerConnector secure = null;
    if (settings.tls && settings.keystore != null) {
      SslContextFactory.Server ssl = new SslContextFactory.Server();
      ssl.setKeyStorePath(settings.keystore.toString());
      ssl.setKeyStorePassword(settings.keystorePassword);
      HttpConfiguration https = new HttpConfiguration(http);
      https.addCustomizer(new SecureRequestCustomizer());
      secure = new ServerConnector(server, new SslConnectionFactory(ssl, "http/1.1"), new HttpConnectionFactory(https));
      secure.setHost("127.0.0.1");
      secure.setPort(0);
      server.addConnector(secure);
      // The users of the container realm (realm.properties next to BerliozHost)
      server.addBean(new HashLoginService("Berlioz administration",
          ResourceFactory.of(server).newResource(BerliozHost.class.getResource("realm.properties").toURI())));
    }
    WebAppContext webapp = new WebAppContext();
    webapp.setContextPath(settings.contextPath);
    webapp.setWar(settings.war.toString());
    webapp.setDescriptor(settings.descriptor.toExternalForm());
    if (settings.sourceWithoutControl) {
      webapp.addOverrideDescriptor(BerliozHost.class.getResource("web-override.xml").toExternalForm());
    }
    // Processes WEB-INF/jetty-env.xml
    webapp.addConfiguration(new EnvConfiguration(), new PlusConfiguration());
    if (secure != null) {
      // The container's own 401 answers without reading the request body, and Jetty 12 then closes the connection:
      // a body that the client sends after its headers can reset it before the client reads the 401. So the request
      // body is loaded before the web application is called. Only here: in the other hosts, the admin filter
      // discards the body of the requests it refuses (RefusedRequestBodyTest)
      server.setHandler(new EagerContentHandler(webapp.get(), new EagerContentHandler.RetainedContentLoaderFactory()));
    } else {
      server.setHandler(webapp.get());
    }
    server.start();
    if (webapp.getUnavailableException() != null) {
      server.stop();
      throw new IllegalStateException("Test host unavailable", webapp.getUnavailableException());
    }
    // The confidential port, where the container redirects plain HTTP requests
    if (secure != null) http.setSecurePort(secure.getLocalPort());
    return new JettyContainer12(server, webapp, connector, secure);
  }

  @Override
  public int port() {
    return this.connector.getLocalPort();
  }

  @Override
  public int securePort() {
    return this.secure != null ? this.secure.getLocalPort() : -1;
  }

  @Override
  public Path webInf() throws IOException {
    return this.webapp.getWebInf().getPath();
  }

  @Override
  public void close() throws Exception {
    this.server.stop();
  }

}
