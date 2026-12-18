# Security view

The Security view of the Application page (`/bzadmin/application?view=security`) encourages good deployment practice with a small set of checks of what the application can observe about itself. It is read-only and needs `VIEW`. It is not an audit: it gives no overall score, counts only the checks to act on and never says that the application is secure. Each check stands alone with one of three results.

| Result | Meaning |
| --- | --- |
| `attention` | A setting the application can observe that should change, for the environment shown. |
| `observed` | A fact, reported without judgement or as expected for the environment shown. |
| `verify` | Something the application cannot establish from inside: the page says what the host must check. |

## Environment hint

The global property `berlioz.admin.environment` (`development` or `production`) tells the view which settings to expect. It is a hint for this view only: it does not change permissions, the [access ceiling](access.md#access-ceiling) or any operation. It is meant for mode-specific configuration.

- **Unset:** the view reports facts and gives no environment-specific attention. A setting that is acceptable only in development, such as full error detail, is `verify`.
- **`development`:** diagnostic and local-HTTP settings are `observed`, described as expected for development rather than warned about. Access and mapping problems still get `attention`.
- **`production`:** those settings get `attention`.
- **Any other value:** treated as unset, and the environment check is `attention`, with the value not shown.

The environment is never inferred from `berlioz.mode`, a host name or the request. The view shows the hint first and prominently, with where it comes from, so that a wrong hint cannot silently make the page look safe.

## Checks

The generator decides the result of each check and writes its category and facts; the stylesheet owns the wording and the links. Each check is atomic: one setting or one thing to verify, so that its result has one reason. Checks appear in this order, grouped by category (`@category`). Under "Result", "Dev." means `development`.

| Category | Check (`@id`) | Facts | Result |
| --- | --- | --- | --- |
| `admin` | `environment` | `value` (`development`, `production` or absent), `source` (`default`, `configured`, `invalid`) | `attention` for an invalid value, otherwise `observed` |
| `admin` | `access-ceiling` | `ceiling`, `source` (as on the Overview) | `observed`. The page is only visible under `view` or `operate` |
| `admin` | `berlioz-mapping` | `value` (`extension`, `prefix` or `none`, from the servlet mappings), `servlet-problem` (`true` when the mappings prevent the admin pages from running, as `InstallationCheck` warns at startup) | `attention` with a servlet problem, otherwise `observed` |
| `admin` | `admin-filter` | `declared` (whether `AdminFilter` is declared) | `attention` when not declared, otherwise `observed` |
| `admin` | `admin-filter-coverage` | `uncovered` (the admin roots that the filter's URL patterns do not cover, from `InstallationCheck.uncoveredRoots`), `by-servlet-name` (`true` when the filter is mapped to servlets by name, which covers what they serve). Only when the filter is declared: the page shows "Not applicable" otherwise | `attention` when a root is uncovered, otherwise `observed` |
| `admin` | `admin-filter-order` | None | Always `verify`: the dispatcher types (`REQUEST`, `FORWARD`, `ERROR`) and the order after the host's authentication cannot be read through the Servlet API |
| `admin` | `fallback-login` | `password` (`none`, `incomplete`, `invalid`, `plain`, `hash`, as `GetAdminLogin`) | `attention` for `incomplete` and `invalid` in every environment. `plain`: `attention` in production, `observed` in dev., `verify` when unset. Otherwise `observed` |
| `admin` | `local-proxy` | `active` (`true` when `berlioz.admin.local-proxy` is set with a plain password, as the filter applies it) | `active`: `attention` in production, `observed` in dev., `verify` when unset. Otherwise `observed` |
| `berlioz` | `configuration-load` | `status` (`GlobalSettings.getLoadDiagnostics().status()`, as the Overview) | `attention` for `reload-failed` and `startup-failed`: the Config page shows the cause and whether Berlioz kept the last valid settings or fell back to defaults; otherwise `observed` |
| `berlioz` | `control-network` | `value` of `berlioz.control.network` (`off`, `loopback`, `lan`; an unrecognized value is reported as `off`, as Berlioz treats it) | `off`: `observed`. `loopback`: `attention` in production, `observed` in dev., `verify` when unset (behind a proxy on the same machine, every request is from loopback). `lan`: `observed` in dev., otherwise `attention` |
| `berlioz` | `control-key` | `configured` (`true` or `false`) | `observed`. Never the key, its length or a strength score |
| `berlioz` | `error-detail` | `value` of `berlioz.errors.detail` (`minimal`, `standard`, `full`; an unrecognized value is reported as `minimal`, as Berlioz treats it) | `full`: `attention` in production, `observed` in dev., `verify` when unset. Otherwise `observed` |
| `berlioz` | `profiling` | `enabled` (`berlioz.profile`) | `true`: `attention` in production, `observed` in dev., `verify` when unset. `false`: `observed` |
| `logging` | `log-retention` | `never-rolled`, `never-deleted`, `time-limited`, `size-limited`, `unknown`: the number of file appenders for each [retention](logging-configuration.md#appenders) | `never-rolled` or `never-deleted` above 0: `attention` in production, `verify` when unset. Otherwise `unknown` above 0: `verify` in every environment. Otherwise `time-limited` above 0: `observed` in dev., otherwise `verify` (logback has no accessor for `totalSizeCap`). Otherwise `observed` |
| `logging` | `log-location` | `exposed` (the number of appenders with a file or archives in the web application, outside `WEB-INF` and `META-INF`), `unknown` (as `log-retention`) | `attention` in every environment when `exposed` is above 0. Otherwise `verify` when `unknown` is above 0, otherwise `observed` |
| `logging` | `audit-log` | `records` (`all`, `refused` or `none`), `level` (the effective level of `org.pageseeder.bzadmin.audit`), `output` (whether an appender that writes receives its events) | `all`: `observed`. Otherwise `attention` in every environment: with `refused` (level `WARN`), successful operations are not recorded |
| `logging` | `log-level` | `level` (of the root logger) | `TRACE` or `DEBUG`: `attention` in production, `observed` in dev., `verify` when unset. Otherwise `observed` |
| `logging` | `request-log-retention` | `container` (as `server-header`) | Always `verify`: the request log is set in the container's own configuration. Jetty's `RequestLogWriter` deletes files after 31 days by default (`retainDays`); Tomcat's `AccessLogValve` never does (`maxDays` is -1) |
| `session` | `session-tracking` | `modes` (`ServletContext.getEffectiveSessionTrackingModes()`: `COOKIE`, `URL`, `SSL`) | `URL` included: `observed` in dev., otherwise `attention` (session IDs in URLs leak through logs, history and the `Referer` header). Otherwise `observed` |
| `session` | `session-cookie-secure` | `configured` (`SessionCookieConfig.isSecure()`) | `observed` when `true`. Otherwise `verify`: `false` is also the value when nothing is configured, and containers can set the attribute themselves, so the page says to check the `Set-Cookie` header |
| `session` | `session-cookie-http-only` | `configured` (`SessionCookieConfig.isHttpOnly()`) | As `session-cookie-secure` |
| `session` | `session-cookie-prefix` | `prefix` (`host` for `__Host-`, `secure` for `__Secure-`, otherwise `none`), `name` only with a standard prefix | `observed`: a prefix is optional |
| `session` | `session-timeout` | `minutes` (`ServletContext.getSessionTimeout()`, Servlet 4.0; zero or less: sessions do not expire) | `observed`. No recommended value is imposed |
| `container` | `jsp-servlet` | `servlet` (`active`, `disabled` or `none`, see [container servlets](#container-servlets)), `mapped` (`true` when an active JSP servlet has URL patterns; only with `active`), `handler` (what handles the JSP extensions, the most exposed: `engine`, `default`, `other`, `no-jsp`, `not-found` or `none`) | `active` and `mapped`, or `handler` `default` or `other`: `verify` in every environment (the application cannot tell whether the host uses JSP, or has JSP files that the default servlet would serve as source: if it does not use JSP, map the JSP extensions to a servlet that answers 404, as Berlioz Kickstart 0.14.8 does, because an unused engine compiles and runs any `.jsp` file that reaches the web application). Otherwise `observed` |
| `container` | `directory-listing` | `servlet` (`jetty`, `tomcat`, `other` or `none`, see [container servlets](#container-servlets)), `allowed` (only for `jetty` and `tomcat`) | `allowed`: `attention` in every environment (no Berlioz application needs listings, and the setting is in `web.xml` or the container's defaults, which every mode shares). `other`: `verify`. Otherwise `observed` |
| `container` | `default-servlet-writes` | `servlet` (as `directory-listing`), `writable` (only for `jetty` and `tomcat`) | `writable`: `attention` in every environment (`PUT` and `DELETE` write into the web application, including JSP files that then run). `other`: `verify`. Otherwise `observed` |
| `container` | `server-header` | `container` (`jetty`, `tomcat` or `other`, from the server information that Berlioz reports) | Always `verify`: the `Server` header is set in `jetty.xml` or `server.xml`, which the application cannot read, and the connector adds it after every filter. Jetty sends its version by default (`sendServerVersion`); Tomcat 8.5 and later send no header unless a connector's `server` attribute is set |
| `container` | `error-pages` | `container` (as `server-header`) | Always `verify`: the container's error pages (the version, server information or stack traces they show) are set in its own configuration |
| `transport` | `request-https` | `secure` (whether this admin request has the `https` scheme as the container sees it, after any forwarded headers it applies) | `observed` when `true`. Otherwise `verify`: a proxy that terminates HTTPS may not forward the scheme |
| `transport` | `client-address` | `address` (`getRemoteAddr()`), `internal` (loopback, private or link-local, as `IpAddress.isInternal`), `header` (`x-forwarded-for` or `forwarded`, the header on the request; absent for none), `applied` (whether the container applied the forwarded address; absent when it cannot be told). Recorded by `AdminFilter` in the verdict (`ClientForwarding`, read with `AdminGuard.forwarding`), since Berlioz generators cannot see headers or the connection; absent outside a request that the filter processed | `applied`: `observed`. Not applied, a header listing other addresses only from an internal address: `attention` in every environment; from a public address it cannot be told (a direct client may send the header itself). No header: `observed` for a public address; an internal one is `observed` in dev., otherwise `verify` (a proxy that sends no header, or a local client). See [client address](#client-address) |
| `transport` | `https-everywhere` | None | Always `verify`: HTTPS for every user and HSTS cannot be established from settings |
| `transport` | `proxy-restrictions` | None | Always `verify`: the proxy's restrictions on `/bzadmin` and on Berlioz control parameters |
| `transport` | `direct-access` | None | Always `verify`: whether the container is reachable without the proxy |

A check whose source is unavailable is left out, and the page shows "Not available" in its row, rather than guessing: for example the servlet context outside a request that the filter processed, a container that does not implement a Servlet 4.0 method, or one that does not report its servlet registrations. Absent is not `observed`.

### Logging

The logging checks, other than `request-log-retention`, read logback's configuration as it is now, as the Configuration view of the Logs page does ([logging configuration](logging-configuration.md)), through `LoggingReview`. They are left out without logback 1.5 or later, and `log-location` also when the web application is not in a directory (`ServletContext.getRealPath("/")` is `null`).

- **Every file appender counts**, started or not: one that stopped because the disk is full still has no limit.
- **Retention** is what logback enforces. The application cannot see another tool, such as `logrotate`, that rotates the files; the fix says so.
- **Location** compares paths as configured and with symbolic links resolved: the directory of the file and, for a rolling file, the directory of its archives up to the first conversion word of the file name pattern. It opens no file and writes no path.
- **Audit** follows levels, additivity and appenders. It does not read turbo filters or the filters of an appender, which can also drop events. When the logger does not exist yet, its closest ancestor applies; the check does not create it.
- **Level** is that of the root logger only. A finer level on another logger is a deliberate choice, shown in the Configuration view of the Logs page.
- **Unknown** are custom rolling policies, a fixed window without a size-based trigger, `SiftingAppender` (which creates appenders as events come), and appenders past the limit of the inspection, counted as one. Other appenders that write to files without extending logback's `FileAppender` are not seen, nor are the container's request logs.

### Client address

`ClientForwarding` compares the address that the container reports with what the request shows of a proxy:

- **Tomcat:** `RemoteIpValve` and `RemoteIpFilter` set the request attribute `org.apache.tomcat.request.forwarded` to `true` when they applied the forwarded headers, and remove `X-Forwarded-For` once they have used every address in it. The attribute means `applied`, with or without a header left. Checked on Tomcat 8.5 and 9.
- **Jetty:** `ForwardedRequestCustomizer` keeps the headers and sets no attribute: the forwarded address is `applied` when it is one of the addresses that `X-Forwarded-For` (comma-separated, every value of the header) or the `for` parameters of `Forwarded` (RFC 7239: quoted, bracketed IPv6, with or without a port) list. Addresses are compared as addresses when both parse (`::ffff:192.0.2.1` is `192.0.2.1`), otherwise as text, ignoring case. Neither header is written.
- **Not applied:** a header lists only other addresses, and the address is internal, as a proxy's usually is. From a public address, `applied` is absent: the client may have connected directly and sent the header itself. On Tomcat, the valve ignores `Forwarded` and requests from a proxy outside `internalProxies` (by default loopback and private ranges) or `trustedProxies`.

The headers are set by the client unless a proxy replaces them, so they are evidence, not proof. A client that connects directly and sends `X-Forwarded-For` with its own address reads as applied, and a client behind a proxy that does not apply the header can list the proxy's address to make it read as applied: the check reads the request, not the container's configuration. Whether Tomcat's `AccessLogValve` logs the forwarded address (`requestAttributesEnabled`) is not visible to the application; the fix says so. The Requests view of the Logs page infers the same from the request log ([request logs](logs.md#request-logs)).

### Container servlets

The container checks read the servlet registrations of the context (`ServletContext.getServletRegistrations()`), which include the servlets that the container's default descriptor adds (Jetty's `webdefault.xml`, Tomcat's `conf/web.xml` or the defaults of an embedded Tomcat), with the host's `web.xml` merged into them. The application cannot tell which descriptor a value comes from, and does not need to: the effective registration is what applies.

**JSP servlet.** A JSP engine is a registration named `jsp`, or one whose class is `org.apache.jasper.servlet.JspServlet`, `org.eclipse.jetty.jsp.JettyJspServlet` or `org.eclipse.jetty.ee8.jsp.JettyJspServlet`; not a servlet that is only mapped to a JSP extension. The JSP servlet is `disabled` when its class is `org.eclipse.jetty.servlet.NoJspServlet` (`org.eclipse.jetty.ee8.servlet.NoJspServlet` in Jetty 12's EE 8 environment), which Jetty registers in place of its JSP servlet when no JSP engine is on the classpath, and `active` for an engine. `none` when there is neither. With several, the check reports the most active: `active` and mapped first.

**JSP extensions.** Whether the JSP servlet exists does not say what a `.jsp` request reaches: the host's `web.xml` or a web fragment can map the JSP extensions to another servlet, which replaces the default descriptor's mapping (the registrations show the effective mappings), and without a mapping the servlet mapped to `/` handles them. The JSP extensions are `*.jsp`, `*.jspf`, `*.jspx`, `*.xsp` and their upper case, as Jetty's default descriptor and Berlioz Kickstart map them (extension mappings are case-sensitive; Tomcat's `conf/web.xml` maps `*.jsp` and `*.jspx` only). For each, the handler is the servlet mapped to it:

| `handler` | Servlet | What a request for an existing file gets |
| --- | --- | --- |
| `engine` | A JSP engine, as above | The page runs |
| `default` | None, and a servlet is mapped to `/`; or the servlet mapped to `/`, or Jetty's or Tomcat's default servlet class | The file's source, with Jetty's and Tomcat's default servlets |
| `other` | Any other class | Unknown |
| `no-jsp` | Jetty's `NoJspServlet` | `500` |
| `not-found` | `org.pageseeder.berlioz.servlet.NotFoundServlet` (Berlioz 0.14.8, which Kickstart 0.14.8 maps to the JSP extensions), matched by class name, so that no Berlioz version is required | `404` |
| `none` | None, and no servlet is mapped to `/` | `404` from the container |

The check reports the most exposed handler, in the order of the table. `no-jsp` and `not-found` are both `observed`, as neither runs nor serves the file, but the finding for `no-jsp` suggests `NotFoundServlet`: a missing page should answer 404, not 500. A Berlioz servlet mapped to a path prefix (`/html/*`) takes precedence over extension mappings within that prefix: there, the JSP extensions reach Berlioz. The check reads registrations only: it does not tell whether the web application has JSP files.

**Default servlet.** The default servlet is the registration mapped to `/`; `none` when there is none (the container then answers what no servlet matches with 404, without listings). Its class says whose defaults apply:

| `servlet` | Class | `allowed` | `writable` |
| --- | --- | --- | --- |
| `jetty` | `org.eclipse.jetty.servlet.DefaultServlet` (Jetty 9.4 and 10), `org.eclipse.jetty.ee8.servlet.DefaultServlet` (Jetty 12's EE 8 environment, with the same parameters, context parameters and defaults; tested on Jetty 12.1) | `dirAllowed`, from the context parameter `org.eclipse.jetty.servlet.Default.dirAllowed` when set, which takes precedence, otherwise the servlet's parameter; `true` when neither is set, as Jetty's default. Berlioz Kickstart's web fragment sets the context parameter to `false`; a host without Kickstart keeps Jetty's default unless its `web.xml` sets it. The check reads the effective value and assumes neither. Jetty reads a value starting with `t`, `y` or `1` (any case) as `true`, any other non-empty value as `false` | Always `false`: Jetty's default servlet does not handle `PUT` or `DELETE` |
| `tomcat` | `org.apache.catalina.servlets.DefaultServlet` (Tomcat 8.5 and 9) | `listings`, as `Boolean.parseBoolean`; `false` when not set | `readonly` set and not `true` (as `Boolean.parseBoolean`); `false` when not set |
| `other` | Any other class, including subclasses (Tomcat's `WebdavServlet`) and Jetty 12's other environments (EE 9 and later use `jakarta.servlet`, which the overlay does not run on) | Absent: the defaults are unknown | Absent |

Only the parameters named here are read, and only to derive the booleans: no parameter value, class name or URL pattern is written.

The default servlet's settings that change behavior rather than security, Jetty's `welcomeServlets` and `redirectWelcome`, are facts of the container on the Application Overview, not checks: see the [Application page](metadata-contract.md#application-page-bzadmin-application).

## Output

The generator `org.pageseeder.bzadmin.application.GetSecurityReview` runs in the `bzadmin-application` service, like the other generators of that page, and the stylesheet shows its output in the Security view only. It requires `VIEW` and writes XML or JSON:

```xml
<security-review environment="production" environment-source="configured">
  <check id="environment" category="admin" result="observed" value="production" source="configured"/>
  <check id="control-network" category="berlioz" result="attention" value="lan"/>
  <check id="session-cookie-secure" category="session" result="verify" configured="false"/>
  <check id="request-https" category="transport" result="observed" secure="true"/>
</security-review>
```

`@id`, `@category` and `@result` are stable; the facts of each check are the attributes in the table above, typed in JSON (booleans, numbers, and arrays for `modes` and `uncovered`, which are space-separated in XML). The order of the checks is the order of the table. Implementation: `GetSecurityReview` gathers the facts; `SecurityChecks` holds the rules, without reading any setting.

## Presentation

The heading has an info button whose popover says what the view is: checks of what the application can observe, which do not establish that it is secure and change nothing. Under it, the view shows four key metrics: the number of checks that need attention (a warning when there are any, with their names), the number to verify on the host, the environment hint and the fallback login. The environment hint and the fallback login are marked as a warning when their check needs attention. The counts are of what to act on only: there is no count of observed checks, no total and no tick, so that no attention does not read as secure.

A one-line note follows when the environment hint needs action: an alert for an invalid value, a warning for `development` (it makes development settings look acceptable), and an accent note when it is not set. There is none for `production`, which the key metric shows. The popover of the Environment hint check explains what each value does.

A panel follows with, on the left, a filter, "Only what needs attention or to be verified", which hides the observed and unavailable rows and the categories left without a row (in CSS, without script), and on the right, the legend of the results, in a few words each. They stack on a narrow screen. Then each category is a table with its heading, in the order above: Admin access, Berlioz configuration, Logging, Sessions, Container, Network and transport. The tables have the same four columns, which line up:

| Column | Content |
| --- | --- |
| Check | The name of the check, with an info button whose popover says **why it matters**: the same guidance as the [security checks guide](../guides/security.md), so that the page is self-contained and links to no external page from a check. |
| Result | Attention uses the warning tag, Observed the plain tag, and Verify an outlined tag, so no result reads as a pass. |
| Finding | A short fact, such as `full`, "Not configured in the application" or "Cannot be seen by the application". For Attention, a "How to fix" disclosure in the warning colour, open; for Verify, a "What to check" disclosure in the accent colour, closed. An open disclosure has a tinted background with an edge in its colour. They depend on the facts (Jetty or Tomcat, the uncovered roots) and, for a setting acceptable only in development without a hint, start with "Unless this host is used for development". |
| Where | Where the check is set: a property (`berlioz.errors.detail`), a part of `web.xml`, a container file (`jetty.xml`, `server.xml`, from the facts), the proxy or the network. A global setting links to the Config page, the fallback login to its Login view, the logging checks to the Configuration view of the Logs page. |

Rows are in a fixed order, not sortable. The page has no colour or wording that suggests a score.

The view ends with **Test from outside** (`#security-outside`): most of what is marked Verify is in front of the application, which tools on the internet can check as users reach the site. It names Qualys SSL Labs (TLS, certificate, HSTS, with the option to keep the host off its public boards), Mozilla HTTP Observatory (headers, including CSP, and cookies), Google's CSP Evaluator and Internet.nl (DNSSEC, CAA, IPv6 and email), the `curl` commands that check the headers, an error page, the redirect from plain HTTP, an admin page that the proxy should refuse and the container's port without a third party, and testssl.sh (TLS on a private network or another port): code blocks with a Copy button, built from the scheme, host, port and context path of the admin request (`header/location`), the host in single quotes for the shell; the container's port is not known, so the command uses `8080` and says to replace it. The redirect command always uses `http` on its default port, and the testssl.sh command always `https`, with the port of the admin request only when that is HTTPS. The admin page follows the host's Berlioz mapping (`f:to-path`). These are the only external links of the view: plain links with `rel="noreferrer"`, without the host name, so that nothing is sent to a tool unless the admin opens it. The fixes of `server-header`, `error-pages`, `https-everywhere`, `proxy-restrictions` and `direct-access` link to the section. The filter does not hide it.

## Constraints

- **Read-only:** opening the view reads settings, servlet context values and the configuration of the logging framework only. It changes no state, sends no request, opens no file and does not create a session.
- **No secrets:** never the password, hash, control key, user names or the values of unrecognized settings. Facts are fixed vocabularies, booleans and numbers, except the session cookie name, which is shown only when it has a standard prefix.
- **No inference beyond the settings:** the view does not claim what cookies browsers receive, which control URLs are reachable from outside, or what the transport guarantees. It says what the host must check instead.
- **Reuse:** the fallback-login status comes from `GetAdminLogin.status`, the mapping and filter checks from `InstallationCheck` and `BerliozMappings`, the load status from Berlioz's load diagnostics, and the ceiling from `AccessCeiling`. The container facts come from `ContainerServlets`, which the Overview uses too, and the logging facts from the inspection of the Logs page. No check duplicates a rule kept elsewhere.
- **No probing:** the container checks read registrations and parameters only. They do not request a directory, a `.jsp` file or a `PUT`, which would be a request and could have side effects.

## Tests

- **Unit tests** (`SecurityChecksTest`): the result of each check for every environment (unset, `development`, `production`, invalid), from the facts. The container facts from servlet registrations (`ContainerServlets`): Jetty's and Tomcat's parsing of each parameter, the precedence of Jetty's context parameter, `NoJspServlet`, JSP engines found by name or class but not by mapping, the handler of the JSP extensions (an engine, the default servlet for an unmapped extension, Berlioz's `NotFoundServlet` on Jetty and on Tomcat, another servlet, nothing, and the most exposed of several), no default servlet, and an unknown class.
- **Logback tests** (`LogbackInspectionTest`): the retention of each rolling policy, a size cap without a maximum history, unknown appenders, files and archives in the web application (directly, by a relative path or by a link) and in `WEB-INF`, and the audit logger by level, additivity and ancestor, and the root level.
- **Packaged-host tests** (`SecurityReviewTest`): the view for each `HostExample`. They check the order and categories of the checks, its facts against the test hosts' descriptors and configuration (`web-container.xml` configures sessions; the others keep the container's defaults), on each test container: on Jetty 10 and Jetty 12 EE 8, `NoJspServlet` (no JSP engine in the test hosts) handling the JSP extensions and no listings, which Kickstart's web fragment turns off, with welcome files from servlets; on Tomcat 9, an active JSP servlet (Jasper, as a Tomcat has it) and listings off, with the JSP extensions handled by Jasper (`engine`, `verify`) with Kickstart 0.14.7, or by Berlioz's `NotFoundServlet` (`not-found`, `observed`) with Kickstart 0.14.8, which maps them: what they reach is the host's mapping, which the test does not pin. `PrefixHostTest`, without Kickstart, checks Jetty's own defaults: listings allowed and needing attention. They also check the environment hint switched by a configuration reload, the absence of the fixture secrets in every format and of `Set-Cookie`, that the page has a table for each category, the filter and the disclosures, and that only the Security view shows the checks.
