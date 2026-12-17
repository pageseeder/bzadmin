# Security checks

The **Security** view of the Application page (`/bzadmin/application.html?view=security`) checks what the
application can observe about its own deployment. Each check has one of three results:

- **Attention:** a setting that should change, for the environment shown. The view says how to fix it.
- **Verify:** something the application cannot establish from inside. The view says what to check on the host.
- **Observed:** a fact, or a setting as expected.

The checks are grouped by category, one table each: Admin access, Berlioz configuration, Logging, Sessions,
Container, and Network and transport. Each row has the check (its info button says why it matters), its
result, a short finding, and where the check is set: a property, a part of `web.xml`, a container file, the
proxy or the network. "Only what needs attention or to be verified" hides the rest.

The view does not score the application or say that it is secure. Opening it changes nothing, sends no
request and shows no password, hash or key. The checks and their rules are specified in the
[Security view contract](../design/security.md).

## Environment

Set a hint in the configuration of each mode, so that the view knows which settings to expect:

```xml
<berlioz>
  <admin environment="production"/>
</berlioz>
```

With `production`, settings meant for development need attention; with `development`, they are shown as
expected. Without a hint, they are marked Verify. Any other value is treated as no hint and reported. The hint
changes this view only: not permissions, the [access ceiling](../access.md#3-limit-access-by-mode-optional) or
any operation. It is never inferred from `berlioz.mode` or the host name, so set it where it is true.

## Admin access

### Access ceiling

`berlioz.admin.access` limits what the host grants: `operate`, `view` or `off`. See
[limit access by mode](../access.md#3-limit-access-by-mode-optional).

### Berlioz mapping

Berlioz must be mapped to `*.html` and `*.xml`, or to `/html/*` and `/xml/*`, for the admin pages and their
operations to run. The console shows the details at startup.

### AdminFilter, its coverage and order

`AdminFilter` must be declared and cover every root of the admin services that Berlioz serves: those it does
not cover are denied. See [map the filter](../access.md#1-map-the-filter). The application cannot read the
dispatcher types of the filter or its order, so check in `web.xml` that it comes after the host's
authentication, for `REQUEST` and the `FORWARD` and `ERROR` dispatches the host uses.

### Fallback login and local proxy

Outside local development, the fallback login needs a password hash, made in the Login view of the Config
page, and `berlioz.admin.local-proxy` must not be set: it lets a plain password cross plain HTTP through a
proxy on the same machine. An incomplete or invalid configuration denies access. See
[the fallback login](../access.md#c-the-fallback-login) and
[in production](../access.md#the-fallback-login-in-production).

## Berlioz configuration

### Configuration load

When the global configuration fails to load, Berlioz keeps the last valid settings (a reload) or uses its
defaults (at startup), so security settings may not be the ones in the file. The Config page shows the cause.

### Control network

`berlioz.control.network` lets requests from a network position use Berlioz control parameters
(`berlioz-reload`, `berlioz-profile`) without a key. `loopback` and `lan` are for development: behind a proxy on
the same machine, every request comes from loopback. Use `off` elsewhere, the default, with a control key or
the admin pages for reloads.

### Control key

`berlioz.control.key` accepts control parameters on any URL with `Authorization: Berlioz <key>`. The view only
says whether one is set. Keep it in configuration that is not shared, and block control parameters at the
proxy if they are not needed from outside.

### Error detail

`berlioz.errors.detail=full` puts exception details in error responses, for development. Use `minimal`, the
default, or `standard` elsewhere.

### Profiling

`berlioz.profile=true` records the time of each generator and transformation, for development. Leave it off
elsewhere.

## Logging

These checks, except the last, read the configuration of logback, and need logback 1.5 or later. The
[Configuration view](../design/logging-configuration.md) of the Logs page shows the appenders, with the
retention of each.

### Log retention

Log files without a limit fill the disk, and keep personal data longer than needed. A file that is never
rolled, or archives that are never deleted, need attention in production. In logback, limit both the age and
the total size:

```xml
<rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
  <fileNamePattern>/var/log/app/app.%d{yyyy-MM-dd}.%i.log.gz</fileNamePattern>
  <maxFileSize>50MB</maxFileSize>
  <maxHistory>30</maxHistory>
  <totalSizeCap>1GB</totalSizeCap>
</rollingPolicy>
```

`maxHistory` limits the age of the archives, not their size, and logback ignores `totalSizeCap` without it.
logback does not let the application read `totalSizeCap`, so files limited by age are marked Verify (Observed
in development): check that the policy has one. If another tool, such as `logrotate`, rotates the files, the
application cannot see it.

### Log location

The container can serve any file of the web application outside `WEB-INF` and `META-INF`. Log files or archives
there need attention in every environment: write them elsewhere, and delete those left behind.

### Audit log

The logger `org.pageseeder.bzadmin.audit` records operations at `INFO`, and refused operations and failed
logins at `WARN` (see [audit](../access.md#audit)). With a higher level, or without an appender that writes,
records are lost without any error, so this needs attention in every environment:

```xml
<logger name="org.pageseeder.bzadmin.audit" level="INFO"/>
```

### Log level

At `DEBUG` or `TRACE`, libraries can log what they process, such as headers, parameters and tokens, and the
files grow much faster. These levels on the root logger need attention in production. Set it to `INFO` or
`WARN`, and a finer level only on the loggers that need it. The check does not judge the levels of other
loggers: the Configuration view of the Logs page lists them.

### Request log retention

The container's request log records the address, user name and URL of every request. The application cannot
read its configuration, so this is always Verify. Check that old files are deleted:

- **Jetty** deletes them after 31 days by default: `retainDays` of the `RequestLogWriter` (with Jetty's
  distribution, `jetty.requestlog.retainDays` in `start.d/requestlog.ini`). With 0, it keeps them for ever.
- **Tomcat** keeps them for ever by default: set `maxDays` of the `AccessLogValve`, in `server.xml`.

## Sessions

### Tracking mode

Session IDs in URLs (URL rewriting) leak through logs, browser history and the `Referer` header. Limit
tracking to cookies in `web.xml`:

```xml
<session-config>
  <tracking-mode>COOKIE</tracking-mode>
</session-config>
```

### Cookie Secure and HttpOnly

The view shows the `Secure` and `HttpOnly` attributes configured in `web.xml` (`<cookie-config>`), one row
each. Unset attributes read as not configured, and containers can add them themselves, so check the
`Set-Cookie` header that browsers receive over HTTPS. To set them in the application:

```xml
<session-config>
  <cookie-config>
    <http-only>true</http-only>
    <secure>true</secure>
  </cookie-config>
</session-config>
```

### Cookie name prefix

Optional: a `__Host-` name restricts the cookie to the host and HTTPS, so another site or subdomain cannot
set it; `__Secure-` only requires HTTPS. The view shows the name only when it has one of these prefixes.

### Timeout

How long a session lasts without a request, from `web.xml` or the container. The view reports it without a
recommended value: choose one for the application's users and risks.

## Container

### JSP servlet

The container's default descriptor usually registers a JSP engine mapped to `*.jsp`. Many Berlioz applications
use no JSP, and an unused engine compiles and runs any `.jsp` file that reaches the web application, so an
active, mapped engine is marked Verify. The check also reports what handles the JSP extensions (`*.jsp`,
`*.jspf`, `*.jspx`, `*.xsp` and their upper case). When no servlet is mapped to them, the default servlet
handles them and serves the source of a JSP file in the web application: this is marked Verify too, as is
another servlet mapped to them.

If the application does not use JSP, map the JSP extensions to a servlet that answers 404. Berlioz Kickstart
0.14.8 maps them to `NotFoundServlet`; with an earlier version, declare it in `web.xml` (Berlioz 0.14.8) or use
any servlet that answers 404. On Tomcat, you can also remove Jasper. Jetty without a JSP engine registers a
servlet that does not run JSP but answers 500. That is Observed, as it runs nothing, but 404 is preferable, as
for any other missing page: Kickstart 0.14.8 maps the JSP extensions to `NotFoundServlet` instead, and the
finding says so.

### Directory listings

The container's default servlet can list the files of a folder that has no welcome file. No Berlioz
application needs it, and the setting is in `web.xml` or the container's defaults, which every mode shares,
so listings need attention in every environment.

- **Jetty** lists directories by default. Berlioz Kickstart's web fragment turns listings off; a host
  without Kickstart must set it in `web.xml`:

  ```xml
  <context-param>
    <param-name>org.eclipse.jetty.servlet.Default.dirAllowed</param-name>
    <param-value>false</param-value>
  </context-param>
  ```

- **Tomcat** does not list them unless the default servlet's `listings` parameter is `true`.

A servlet mapped to `/` that is neither Jetty's nor Tomcat's default servlet is marked Verify: its defaults
are unknown.

### Default servlet writes

Tomcat's default servlet with `readonly` set to `false` accepts `PUT` and `DELETE`, which write into the web
application, including JSP files that then run. It needs attention in every environment: remove the
parameter, or set it to `true`. Jetty's default servlet does not accept them.

### Server header and error pages

Some settings are in the container's own configuration, which the application cannot read, so these two
checks are always Verify. Check that responses do not show the server's version in the `Server` header, and
that the container's error pages do not show its version, server information or stack traces:

- **Jetty** sends its version in the `Server` header by default: set `sendServerVersion` of the HTTP
  configuration to `false` (with Jetty's distribution, `jetty.httpConfig.sendServerVersion=false` in
  `start.d/server.ini`). Error pages are set by the error handler, in `jetty.xml`.
- **Tomcat** 8.5 and later send no `Server` header unless a connector's `server` attribute is set: remove
  it, or set it to a value without a version. Error pages are set by the `ErrorReportValve` (`showReport`,
  `showServerInfo`), in `server.xml`.

The application itself can also set a `Server` header, and a proxy can add or remove one. Check the headers
that users receive, as in [test from outside](#test-from-outside).

## Network and transport

The application cannot see what is in front of it. The view reports whether the admin request reached the
container over HTTPS, as the container sees it: plain HTTP is marked Verify, since a proxy that terminates
HTTPS may not forward the scheme (`X-Forwarded-Proto` or `Forwarded`).

It also reports the client address of the admin request, and whether the container applied the address that a
proxy forwards. Without it, every request comes from the proxy: the fallback login limits all clients
together, and the audit log and request logs show the proxy's address.

- **Applied (Observed):** Jetty's `ForwardedRequestCustomizer` (the `http-forwarded` module) keeps the headers,
  and the address is one of those they list; Tomcat's `RemoteIpValve` marks the request it applied them to.
- **Not applied (Attention):** `X-Forwarded-For` or `Forwarded` lists other addresses only. Tomcat's
  `RemoteIpValve` reads `X-Forwarded-For`, not `Forwarded`, and only from its `internalProxies` or
  `trustedProxies`. With no proxy in front, a client sent the header itself.
- **No header:** a public address is Observed. An internal one (loopback, private or link-local) is Verify,
  Observed in development: it may be a proxy that sends no header, or a local client.

For request logs, Tomcat's `AccessLogValve` also needs `requestAttributesEnabled="true"`, which the
application cannot see. The other checks are always Verify:

- **HTTPS and HSTS:** every user reaches the application over HTTPS, and responses have a
  `Strict-Transport-Security` header.
- **Proxy restrictions:** the proxy restricts `/bzadmin` and Berlioz control parameters.
- **Direct access:** the container cannot be reached without the proxy.

See [proxies](../access.md#proxies-and-context-paths) and [test from outside](#test-from-outside).

## Test from outside

The Security view checks what the application can see from inside. Most of what it marks Verify is in front
of it, and is best checked from the internet, as users reach the site. The view ends with a few tools that
do so; the online tools cannot reach a site on a private network.

- [Qualys SSL Labs](https://www.ssllabs.com/ssltest/): the TLS configuration and certificate, and HSTS.
  Tick "Do not show the results on the boards" to keep the host off its public lists.
- [Mozilla HTTP Observatory](https://developer.mozilla.org/en-US/observatory): the security headers of a
  page, including `Content-Security-Policy` and `Strict-Transport-Security`, and its cookies.
- [CSP Evaluator](https://csp-evaluator.withgoogle.com/): a closer look at a `Content-Security-Policy`.
- [Internet.nl](https://internet.nl/): the domain of the site, such as DNSSEC, CAA and IPv6, as well as HTTPS,
  and in a separate test the email of the domain, such as DMARC.

Or with `curl`, from outside the network:

```sh
curl -sI https://example.org/              # headers: Server, Strict-Transport-Security, Set-Cookie
curl -s https://example.org/missing-page   # an error page: no version or stack trace
curl -sI http://example.org/               # plain HTTP: should redirect to HTTPS
curl -sI https://example.org/bzadmin/application.html   # an admin page: the proxy should refuse it
curl -sI http://example.org:8080/          # the container's own port: should not answer
```

Request the admin page from a network that should not have access to it. A login page or a `401` from the
application means that the request got past the proxy.

For a site on a private network, or another port than 443, [testssl.sh](https://testssl.sh/) checks the TLS
configuration and certificate from a terminal that can reach the site, without an online tool:

```sh
testssl.sh https://example.org
```

The view shows these commands for the host and context path of the admin request, each with a Copy button;
replace `8080` with the port of the container's connector.

The view links to these tools without sending them anything: nothing reaches them unless the admin opens
a link, and never the host name.

### Other tools

The view does not list these, which need more care or belong elsewhere:

- [HSTS preload](https://hstspreload.org/) submits a domain to the list that browsers include. It applies to
  every subdomain and is slow to undo: submit a domain only when all of them will always use HTTPS.
- Active scanners, such as [ZAP](https://www.zaproxy.org/) or [Nuclei](https://github.com/projectdiscovery/nuclei),
  send requests that can change data or load the site. Run them only with authorization, preferably on a staging host.
- Known vulnerabilities in libraries are best found in the build of the host, for example with
  [OWASP Dependency-Check](https://owasp.org/www-project-dependency-check/) or [Trivy](https://trivy.dev/).
