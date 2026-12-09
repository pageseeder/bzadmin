# Security checks

The **Security** view of the Application page (`/bzadmin/application.html?view=security`) checks what the
application can observe about its own deployment. Each check has one of three results:

- **Attention:** a setting that should change, for the environment shown.
- **Observed:** a fact, or a setting as expected.
- **Verify:** something the application cannot establish from inside: check it on the host.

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

## Access ceiling

`berlioz.admin.access` limits what the host grants: `operate`, `view` or `off`. See
[limit access by mode](../access.md#3-limit-access-by-mode-optional).

## Admin mappings

Berlioz must be mapped to `*.html` and `*.xml`, or to `/html/*` and `/xml/*`, and `AdminFilter` must be declared
and cover the admin services: see [map the filter](../access.md#1-map-the-filter). The application cannot read
the dispatcher types of the filter or its order, so check in `web.xml` that it comes after the host's
authentication, for `REQUEST` and the `FORWARD` and `ERROR` dispatches the host uses.

## Fallback login

Outside local development, the fallback login needs a password hash, made in the Login view of the Config
page, and `berlioz.admin.local-proxy` must not be set. An incomplete or invalid configuration denies access.
See [the fallback login](../access.md#c-the-fallback-login) and
[in production](../access.md#the-fallback-login-in-production).

## Configuration load

When the global configuration fails to load, Berlioz keeps the last valid settings (a reload) or uses its
defaults (at startup), so security settings may not be the ones in the file. The Config page shows the cause.

## Control network

`berlioz.control.network` lets requests from a network position use Berlioz control parameters
(`berlioz-reload`, `berlioz-profile`) without a key. `loopback` and `lan` are for development: behind a proxy on
the same machine, every request comes from loopback. Use `off` elsewhere, the default, with a control key or
the admin pages for reloads.

## Control key

`berlioz.control.key` accepts control parameters on any URL with `Authorization: Berlioz <key>`. The view only
says whether one is set. Keep it in configuration that is not shared, and block control parameters at the
proxy if they are not needed from outside.

## Error detail

`berlioz.errors.detail=full` puts exception details in error responses, for development. Use `minimal`, the
default, or `standard` elsewhere.

## Profiling

`berlioz.profile=true` records the time of each generator and transformation, for development. Leave it off
elsewhere.

## Session tracking

Session IDs in URLs (URL rewriting) leak through logs, browser history and the `Referer` header. Limit
tracking to cookies in `web.xml`:

```xml
<session-config>
  <tracking-mode>COOKIE</tracking-mode>
</session-config>
```

## Session cookie

The view shows the `Secure` and `HttpOnly` attributes configured in `web.xml` (`<cookie-config>`). Unset
attributes read as no, and containers can add them themselves, so check the `Set-Cookie` header that browsers
receive over HTTPS. A `__Host-` name also restricts the cookie to the host and HTTPS.

## Session timeout

How long a session lasts without a request, from `web.xml` or the container. The view reports it without a
recommended value: choose one for the application's users and risks.

## JSP servlet

The container's default descriptor usually registers a JSP engine mapped to `*.jsp`. Many Berlioz applications
use no JSP, and an unused engine compiles and runs any `.jsp` file that reaches the web application, so an
active, mapped engine is marked Verify. If the application does not use JSP, remove the engine from the
container (on Tomcat, Jasper), or its mapping from the container's default descriptor. Jetty without a JSP
engine registers a servlet that does not run JSP: nothing to do.

## Directory listings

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

## Default servlet writes

Tomcat's default servlet with `readonly` set to `false` accepts `PUT` and `DELETE`, which write into the web
application, including JSP files that then run. It needs attention in every environment: remove the
parameter, or set it to `true`. Jetty's default servlet does not accept them.

## Container configuration

Some settings are in the container's own configuration, which the application cannot read, so this check is
always Verify. Check that responses do not show the server's version in the `Server` header, and that the
container's error pages do not show its version, server information or stack traces:

- **Jetty:** `sendServerVersion` of the HTTP configuration and the error handler, in `jetty.xml`.
- **Tomcat:** the `server` attribute of each connector, and the `ErrorReportValve` (`showReport`,
  `showServerInfo`), in `server.xml`.

## Transport

The application cannot see what is in front of it. Check that every user reaches it over HTTPS (with HSTS), that
the proxy restricts `/bzadmin` and Berlioz control parameters, and that the container cannot be reached without
the proxy. See [proxies](../access.md#proxies-and-context-paths).
