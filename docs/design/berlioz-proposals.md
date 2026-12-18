# Proposals for Berlioz

What Berlioz could fix or expose so that Berlioz Admin needs fewer workarounds. Berlioz's
responsibility is functional; these proposals only concern behavior and state that Berlioz already
owns, where handling them inside Berlioz is more correct, more efficient or more secure than
reconstructing them in an overlay. Each lists what the overlay would then remove. The overlay keeps
its current code until a replacement is released, adopted and tested
([architecture](../architecture.md)).

Berlioz 0.14.7 is the reference and the minimum since bzadmin 0.14.2 (0.14.6 since 0.14.1); fixes are marked with the release that includes them.
Items are grouped by kind, most valuable first.

## Principle

A proposal belongs in Berlioz when the overlay would otherwise:

- **copy Berlioz internals**: parse Berlioz's files a second time, repeat its rules, or depend on
  resources that are not a public API, so that it can drift from what Berlioz does;
- **guess Berlioz's state** that only Berlioz knows, such as what it loaded, when, and whether it failed;
- **repeat a security check** on every component, where one check inside Berlioz would cover them all,
  including components added later.

Administration policy stays in the overlay: who may see or operate, the fallback login, CSRF and
origin checks, audit, presentation, and the optional integrations that the host owns (caches, logging
backends, PSML). Berlioz must not depend on Berlioz Admin.

## Defects

Defects to fix in the next Berlioz release are listed here, each with a report draft.

### Error pages answer 500 on Jetty 12 for a POST sent with `Expect: 100-continue`

On Jetty 12's EE 8 environment, when a POST sent with `Expect: 100-continue` is refused before its body is read,
and Berlioz renders the error page, the client gets 500 instead of the status of the error. This applies to the
container's 401 of a security constraint, and to any servlet's `sendError`, such as 404 or 400. Browsers do not
send `Expect: 100-continue`; curl sends it for larger request bodies, and other HTTP clients can be set to.

Observed with Berlioz 0.14.8 and Kickstart's error page, in the packaged test hosts (Java's HTTP client with
`expectContinue(true)`, a form body of 62 bytes):

| Refusal of the POST | Jetty 12.1.16 EE 8 | Jetty 10.0.26 | Tomcat 9.0.123 |
| --- | --- | --- | --- |
| Container constraint, BASIC (401) | 500 | 401 | Timed out: not established, and outside this report |
| `sendError(404)` from a servlet | 500 | 404 | 404 |
| `sendError(400)` from a servlet | 500 | 400 | 400 |

Without `Expect: 100-continue`, every container answers with the status of the error.

Each such request also makes Jetty log a warning with the full stack trace, about 185 lines in the test hosts' logs.
Any client can cause it without credentials, by adding the header to a POST, so the defect can be used to flood the
logs, not only to change the status.

**Cause.** The client sends only the headers, then waits for `100 Continue`. The container answers with an error
instead, without asking for the body, and dispatches it to Berlioz's error page. Kickstart's error page goes
through `ErrorHandlerServlet.forwardAutoRequest` to a Berlioz service, whose parameters
`GeneratorDispatch.configure` builds with `HttpRequestWrapper.toParameters`, which calls `getParameterMap()` on the
request that failed. That reads the form body of the original POST. Jetty 12 does not ask the client for the body once the
response has an error status (as the exception suggests; not checked in Jetty's sources), so the read fails: `UncheckedIOException: Unable to extract form parameters`, caused by
`IOException: Unconsumed`. Nothing catches it, and Jetty answers 500. Jetty 10 and Tomcat answer with the status of the
error, presumably because they still send `100 Continue` when the application first reads the body (not checked in
their sources).

**Fix.** While an error is rendered (`javax.servlet.error.status_code` set), do not read the parameters of the
request body: take only the query string and the URI template variables, as `berlioz-reload` is already ignored
then. This is also the first option of [request parameters in error output](#request-parameters-in-error-output),
so that one change fixes both. At the least, a failure to read the parameters in an error dispatch should leave the
body parameters out rather than replace the status of the error with 500.

**Overlay.** Nothing to remove: `AdminFilter` reads and discards the body of the requests it refuses before
answering ([access design](access.md)); its refusals are not error dispatches. Whether that read lets the container
ask for the body with `Expect: 100-continue` is not tested. The refusals of the container and of other servlets are outside the filter. The packaged-host tests send POSTs without
`Expect: 100-continue`.

**Report draft.**

> **Error page answers 500 instead of the error status on Jetty 12 for a POST with `Expect: 100-continue`**
>
> On Jetty 12 (EE 8), a POST sent with `Expect: 100-continue` that is refused before its body is read (the 401 of a
> container security constraint, or `sendError(404)` from a servlet) gets 500 when Berlioz renders the error page.
> `HttpRequestWrapper.toParameters` calls `getParameterMap()` in the error dispatch, which reads the body of the
> failed request; Jetty 12 does not ask the client for the body once the response has an error status, and throws
> `UncheckedIOException: Unable to extract form parameters` (`IOException: Unconsumed`), which is not caught.
> Jetty 10 answers with the error status in every case, and Tomcat 9 for `sendError`.
>
> Each such request makes Jetty log a warning with the full stack trace (about 185 lines). Any client can cause it
> without credentials, which can be used to flood the logs.
>
> To reproduce: Berlioz 0.14.8 with Kickstart on embedded Jetty 12.1.16 EE 8, a servlet that calls
> `sendError(404)`, and a form POST to it with Java's `HttpClient` and `expectContinue(true)`: 500, where the
> same request without `expectContinue` gets 404. Not yet tried on Jetty 12.0 or with curl.
>
> Suggested fix: while an error is rendered, build the generator parameters from the query string and URI
> variables only, without the request body.

### Fixed in Berlioz 0.14.6

Released on 2026-11-12. The overlay requires 0.14.6 since 0.14.1, and removed or simplified its
workarounds as below.

| Defect | Fix in Berlioz | Since the overlay requires 0.14.6 |
| --- | --- | --- |
| `RedirectFilter` or `RelocationFilter` without a `config` parameter failed every request with a `NullPointerException` (500) | The filter passes requests through, as its startup warning says. A configuration file without rules is now logged as a warning, and every log message of both filters names the filter instance | The `no-config` report stays useful as information, but no longer warns of failing requests |
| An error dispatch was matched by method | When rendering an error (`javax.servlet.error.status_code` set), `BerliozServlet` looks the service up as GET (HEAD stays HEAD), so the error page and its message are kept for POST, PUT, DELETE, PATCH and QUERY. `ErrorHandlerServlet` handles every method (no more 405 for PUT and DELETE, 501 for PATCH). Resetting an error response keeps `WWW-Authenticate`, `Proxy-Authenticate`, `Allow` and `Retry-After`, which also restores the `Allow` header of a 405 with `berlioz.errors.handle=true` | Adopted (2026-11-12): the [error page for 401](../access.md#error-page-for-401) is documented as needed for 0.14.5 only, and the known-defect test became `challengesEveryMethodWithoutErrorPage`, on Jetty and Tomcat |
| With `berlioz.errors.handle=false`, Berlioz set `javax.servlet.error.exception` before `sendError`, which Tomcat answered 500 | Berlioz sets `javax.servlet.error.exception` and `exception_type` only when it renders the error itself. The exception is passed in a new public attribute, `ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION` (`org.pageseeder.berlioz.error_exception`), which `ErrorHandlerServlet` and `GetErrorDetails` read when the standard one is absent. This applies to Jetty as well | Adopted (2026-11-12): the known limitation on Tomcat is removed, and the host tests expect 400 on Tomcat (`Container.invalidParameter` removed). No overlay code reads the exception of an error |
| `AppInitializer.configureLogger` reset the logback context before parsing the file, so a last file that failed to load (malformed XML, a file that cannot be read) left root at DEBUG with no appender: nothing was logged | When no logback file that exists can be loaded, Berlioz configures a console appender at INFO and says so on the console and in a warning | The [logging configuration](logging-configuration.md) verdict `not-writing` no longer arises from a failed file after Berlioz's reset; keep it for configurations that write nowhere |
| `AppInitializer.configureLogger` reported "logback config file OK" when Joran recorded errors. With logback 1.5, an appender with an unknown class leaves the whole file unapplied (root at DEBUG, no appender), not only that appender | Berlioz prints the WARN and ERROR statuses added by the file, reports it as loaded with errors and logs a warning; the file is kept, as logback does | Keep the verdict `problems`: Berlioz reports on the console and in the log, which the overlay does not read |
| A logging file that failed to load was silently replaced by the next candidate, for example `logback.xml` after a malformed `logback-<mode>.xml` | Berlioz says on the console that it uses the later file and logs a warning naming the failed one | The view can refer to that warning; the [logging initialisation](#logging-initialisation) snapshot tells which file is in use |
| An error dispatch applied `berlioz-reload` again: an error page receives the parameters of the request that failed, so an authorized reload that caused the error, such as `berlioz-reload=services` with an invalid services file, was requested again while the error page rendered | Reload scopes are never applied while an error is rendered (`javax.servlet.error.status_code` set), by `BerliozServlet`, `RedirectFilter` and `RelocationFilter` alike. `berlioz-profile` still applies | Nothing to remove: the overlay has no workaround. An error on a control POST no longer reloads twice |
| Rules reloaded by `RedirectFilter` or `RelocationFilter` were held in a field that was not safely published, so other request threads were not guaranteed to see them | The rules are published through a `volatile` field | Nothing to remove |
| `redirect-mapping-1.0.dtd` declared `permanent (true \| false)` | The DTD declares `(yes \| no)`, as the schema and the parser do; a test validates against the shipped DTD. The public copy at `pageseeder.org/schema/berlioz/` is not part of the release and needs the same correction | The `invalid` report stays for files that really are invalid; `true` and `false` are now invalid under the DTD as well |

## Implemented in Berlioz 0.14.6

Released on 2026-11-12 (Berlioz theme 18, items 11 to 15), and adopted by the overlay, which requires 0.14.6
since 0.14.1. Each item was adopted against a release candidate; 0.14.6 is identical to 0.14.6-rc.3.

### Redirect and relocation filters

`GetRedirectConfig` (content `redirect-config`) and `RedirectFilter.diagnosticSnapshot()` (the same as
`RelocationFilter.diagnosticSnapshot()`) report every initialized filter instance, sorted by type, then
name: `name`, `type` (`redirect` or `relocation`), `config` (the parameter, relative to `WEB-INF`,
omitted when unsafe), `exists`, `status` (`no-config`, `not-loaded`, `loaded`, `failed`), `loaded` (time
of the last load), `reload-pending`, `failure` (generic, or the loader's message and its cause when
`berlioz.errors.detail` is not `minimal`), `rule-count`, `ignored-count`, `limit` (when a list has more
than 2000 entries), the rules loaded (`from`, `to` and, for redirects, `permanent`), and the rules that
the filter ignores because a pattern is missing or invalid (`ignored-rule`: `position` among the rules of
the file, from 1, `reason` `missing-from`, `invalid-from`, `missing-to` or `invalid-to`, `from`, `to`). Targets are redacted with `Redaction.redactUriPattern`
(password of the user information, query values other than a template expression `[REDACTED]`; see
[redaction of values](#redaction-of-values)). XML and
JSON; one snapshot per request for the content and the ETag.

Adopted on the overlay's `dev` branch against 0.14.6-rc.1 (2026-11-12; [redirects](redirects.md)):

- **Removed:** `MappingFile`, `MappingParser`, the copied DOCTYPE handling and the use of
  `schema/*.xsd` in `org.pageseeder.bzadmin.redirect`, and `Targets.redact`. The view
  shows the rules Berlioz applies, not the file.
- **Kept:** the filter registrations from the Servlet API (`not-mapped`, URL patterns, servlet names),
  matched to the snapshot by filter name; `duplicate-from` and `forwards-to-admin`, computed from the
  loaded rules; `ignored-rule`, from the ignored rules of the snapshot. Rule positions follow from the
  positions of the ignored rules, since the loaded rules are in file order.
- **Changed:** `missing`, `unreadable` and `invalid` became `failed` with `exists` and the failure
  message; `not-loaded` is new (a filter loads its rules on its first request), and so is
  `not-initialized`, for a registration without a snapshot entry. The snapshot is read with `entries()` ([read access](#read-access-to-diagnostic-snapshots)).

### Reloads that reach every filter

A reload with the `redirects` scope applied only to the filters that the reload request passed
through. Berlioz now keeps a reload counter, incremented once per request with the authorized
`redirects` scope, by `BerliozServlet` or by a filter; each filter reloads its rules on its next request
once the counter has changed. `X-Berlioz-Reload` lists `redirects` for a reload through the servlet when
a filter with a `config` file is initialized. The reload is lazy: an invalid file shows on the filter's
next request, as `status="failed"` in the snapshot, not in the reload response; `reload-pending` shows
a reload not applied yet. A registry of reloadable components, which would reload on the control request
itself, was set aside as more mechanism than the problem needs (2026-11-11).

Adopted with the filter snapshot (2026-11-12):

- **Removed:** the `reload-not-covered` warning and its mapping analysis (`FilterRegistrations.matches`,
  `coversReload` and `reloadPaths`).
- **Changed:** "Reload everything" reports `redirects` whenever the host maps a filter with a
  `config` file, whatever its mapping; the view shows `reload-pending` until a filter's next request.

### Redaction of values

`Redaction.redact(name, value)` and `redactHeader(name, value)` now also redact by value when the
name is not sensitive (`Redaction.redactValue`): the password of a URL anywhere in the value (the whole
user information without `:`), and the value of a parameter with a sensitive name after `?`, `&`, `;`,
whitespace or at the start. This applies to `GetGlobalConfig`, `GetSystemProperties` and the request
headers and parameters of error details, in XML and JSON. `GetSystemProperties` also replaces the program
arguments of `sun.java.command`. Redirect targets use `Redaction.redactUriPattern`, with the same user
information rule: a target keeps its user name now (`https://user:[REDACTED]@host/`), where it was removed.

Adopted on the overlay's `dev` branch against 0.14.6-rc.1 (2026-11-12):

- **Removed:** the overlay's `GetSystemProperties` and `SystemProperties`; the System page uses
  Berlioz's generator through the guard delegate `guard.berlioz.system.GetSystemProperties`.
  `Targets.redact` went with the [filter snapshot](#redirect-and-relocation-filters).
- **Changed:** the [system properties](metadata-contract.md#system-properties) rules also match a
  parameter after whitespace (`host=db password=s3cret`), and `sun.java.command` keeps a main class
  even when an argument is a JAR. The global configuration is redacted by value as well.

### Logging initialisation

`AppInitializer.loggingSnapshot()` and the `GetLoggingConfig` generator (content `logging-config`) report what
`AppInitializer.configureLogger` did at startup (Berlioz theme 18, item 14): `initialised` (`false` when Berlioz
was not started by `AppInitializer`), `framework` (`logback`, `log4j` or `none`), `backend` (the SLF4J backend:
`logback`, `log4j2`, `jul`, `simple`, `nop` or `unknown`), `configuration` (`file`, `console-default`, `native`
with `berlioz.logging=native`, or `none`), `mode`, `logger-factory` (the SLF4J factory class), `time`,
`console-default` (no file could be loaded, logback logs to the console at INFO), `native-setting` (a set
`logback.configurationFile`, `log4j2.configurationFile` or `java.util.logging.config.file`, with its value, as a
hint), and each candidate in the order considered, up to the one in use: `framework`, `location` (`appdata` or
`webinf`), `path` relative to it, `outcome` (`absent`, `ignored` when SLF4J is not bound to logback, `loaded`,
`loaded-with-errors`, `failed`), `in-use`, `problem-count`, and, when `berlioz.errors.detail` is not `minimal`,
`failure` and at most 20 `problem` (`level`, `message`). Absolute paths are never reported: those of `WEB-INF`
and the application data folder are replaced by `[webinf]` and `[appdata]` in messages and in the
`native-setting` value, which are redacted. XML and JSON; one snapshot per request for the content and the ETag.
It reports the startup only, not a later reconfiguration. Checked against 0.14.6-rc.1.

Adopted in the [logging configuration](logging-configuration.md#startup) (designed 2026-11-12, implemented
2026-11-13 against 0.14.6-rc.3):

- **Removed from the design:** the overlay's copy of the candidate order, computed from `GlobalSettings`, with
  absolute paths, and the 0.14.5 behavior it worked around (a failed file leaving root at DEBUG without an
  appender, errors reported as OK).
- **Changed:** the startup section shows what Berlioz tried and what loaded, relative to its folders, and the
  verdict has `startup-file-failed`, `startup-file-with-errors` and `startup-console-default` issues while no
  reset was observed since startup. An `unsupported` verdict keeps the startup, to show logback files that
  Berlioz ignored. The resets observed by the adapter and the scan watch list stay, since they cover
  reconfigurations after startup. The snapshot is read with `fields()`
  ([read access](#read-access-to-diagnostic-snapshots)).

### Configuration load status

`GlobalSettings.getLoadDiagnostics()` (`ConfigLoadDiagnostics`) and `GetGlobalConfig` report the outcome of the
last attempts to load the global configuration (Berlioz theme 18, item 15). A configuration reload that fails keeps
the last valid configuration, as in 0.14.5, but is no longer only logged. On the root: `load-status` (`pending`,
`ready`, `startup-failed` when no load has succeeded and every option has its default value, `reload-failed` when
the last valid properties are kept and listed), `loaded` (last successful load) and `failed` (last failed attempt,
only while it has failed), ISO 8601. After a failure, `load-failure` follows the properties, kept until the next
successful load: `source` (the name of the file that failed, such as `config-dev.xml`) and a generic message; when
`berlioz.errors.detail` is not `minimal`, `line` and the parser's description of the error, with the paths of
`WEB-INF` and the application data folder replaced by `[webinf]` and `[appdata]` and redacted with
`Redaction.redactValue`. JSON uses `loadStatus` and `loadFailure`. The ETag changes with the load status and the
time of a failure. Same shape as the service load diagnostics of `ListRuntimeServices`, without `retry-after`,
since the configuration is only reloaded on request. `properties/@source` is unchanged: it names the mode file when
there is one, even when that file is the one that failed.

Adopted on the overlay's `dev` branch against 0.14.6-rc.1 (2026-11-12):

- **Removed:** the guess in `GetApplicationSummary.configuration`: `empty` stood for an empty or failed
  configuration, and a failed reload showed `loaded` with the last valid properties.
- **Changed:** `status/@configuration` is Berlioz's `load-status`, or `none` when ready without a file
  (`loaded` became `ready`). The `global-config` view has an alert for `reload-failed` and `startup-failed`
  like the one for services, with the file that failed, and the time of the last load.
  `GetBerliozControl` reports `configuration` after a reload, so the Config page says when the
  configuration failed to reload instead of pointing to the logs. The `global-config` content of the
  `config.xml` fixture is from a new capture.

### Read access to diagnostic snapshots

`ConfigurationSnapshot.entries()` and `fields()` return the content of a snapshot, such as
`RedirectFilter.diagnosticSnapshot()` or `AppInitializer.loggingSnapshot()`, as unmodifiable maps keyed
by the names of the XML/JSON schema. Values are a `String`, `Boolean`, `Long`, `List<String>`, nested map
or list of maps; a field without a value is omitted. Checked against 0.14.6-rc.2.

Adopted on the overlay's `dev` branch (2026-11-12):

- **Removed:** `CapturedOutput`, the `OutputWriter` that captured `writeTo` into maps, and its test of
  unbalanced output.
- **Kept:** its typed reads (`text`, `number`, `flag`, `object`, `objects`), as `SnapshotFields`, which
  read a field of another type as absent. `GetRedirectFilters` reads the filters with `entries()`; the
  [logging configuration](logging-configuration.md#startup) reads the startup with `fields()`.

### Consistent folder placeholders

Berlioz's diagnostics replace the application data and `WEB-INF` folders with the same tokens, `[appdata]` and
`[webinf]`: the configuration load failure (`GlobalSettings`) used `[app-data]` and `[WEB-INF]`, which became
`[appdata]` and `[webinf]` after 0.14.6-rc.1, as in the logging snapshot, its `native-setting` and the candidate
`location` (`appdata` or `webinf`, from `LoggingSetup`).

Adopted (2026-11-13): no change in the overlay, since no code or fixture reads either spelling.

## Diagnostics of Berlioz's own state

### Configuration and reload results

Already tracked in the [metadata contract](metadata-contract.md):

- the effective value of each global property and its origin (file, deprecation alias, system
  property);
- the provenance of the effective cache control of a service;
- a stable schema for `ListRuntimeServices`.

## Security inside Berlioz

### An authorization hook for services

Every Berlioz generator used by an admin service is wrapped in a delegate that checks the verdict of
`AdminFilter` before calling it (13 delegates in `org.pageseeder.bzadmin.guard`), so that a generator
invoked outside the filter's route denies. A hook in Berlioz, checked before any generator of a service
or group runs, would do this once: for example an authorizer declared on a services group, called with
the request and the service, failing closed when it denies or fails.

- **Secure:** a generator added to an admin service later is covered without a new delegate; direct
  invocation goes through the same check.
- **Efficient:** one check per request instead of one per generator.
- **Removes:** the guard delegates, and the class names shown through them.

### Request parameters in error output

Berlioz lists every request parameter in the header of its XML output (`header/http-parameters`), also
when it renders an error page. On Tomcat, the error dispatch of a response the container sent itself, such
as the 401 challenge of container authentication, carries the parameters of the original POST, so a
password posted to an admin operation without credentials comes back in the `.xml` or `.src` error page.
Berlioz already redacts the request parameters of its error details (`Redaction`), but not this header.
Berlioz could leave out the parameters of the request body from the header while an error is rendered
(`javax.servlet.error.status_code` set), as it already ignores reload scopes then, or redact
`http-parameters` with `Redaction.redact(name, value)`, as it does the error details.

- **Secure:** values posted to any service, not only bzadmin's, stay out of error pages and of the header.
- **Removes:** the Tomcat exception in `AccessPolicyTest.assertChallenged` and the [known limitation of
  0.14.2](../release/0.14.2.md#known-limitations).

## Rejected

Proposed and declined on 2026-11-11. The overlay keeps the code named in each item.

- **Control parameters on declared services only:** let a service declare the control it accepts, such
  as `control="reload:services"`, and apply control parameters only on such services, and only for POST.
  Which admin URLs accept control is administration policy, which stays in the overlay
  ([principle](#principle)). Berlioz already closes control parameters by default and requires
  authorization for them. A service attribute would add configuration to Berlioz and break every
  application that uses `?berlioz-reload=` today. Its strongest argument, control applied again while an
  error page renders, is fixed in 0.14.6 ([defects](#fixed-in-berlioz-0146)). The overlay keeps its
  control-parameter policy (`AdminFilter.CONTROL_SERVICES`).
- **Reload scopes applied, for generators:** the generators that run on a control request are admin
  generators, and the `X-Berlioz-Reload` response header already gives the client the scopes applied;
  the frontend reads it.
- **Stable schemas for every `@Beta` generator used:** too open-ended to commit to. A stable
  `ListRuntimeServices` schema is planned for Berlioz 1.0; another generator can be proposed on its own,
  with the fields the overlay relies on.
- **Public thread and JVM metric helpers:** make Berlioz's package-private `Threads` and
  `OptionalMetrics` public, or add the thread origin and activity to Berlioz's `ListThreads`. Thread
  classification is a presentation heuristic, which Berlioz already decided stays in the overlay, and
  public helpers would become API that Berlioz must keep stable for a few lines of MBean access. A metric
  that Berlioz generators lack can be proposed as a field of the generator. The overlay keeps
  `OptionalMetrics`, `ThreadOrigin`, `ThreadDetails`, `ListThreads` and `GetThreadInfo`.

## Not proposed

- **Filter registrations:** the Servlet API exposes them; the overlay reads them directly.
- **Cache providers, log files, PSML roots:** the host owns these integrations; Berlioz has no reason to
  know them.
- **Installation checks:** the overlay checks the mappings it needs at startup; Berlioz could warn about
  an HTML mapping without the XML one, but that is a convenience, not a gap.
