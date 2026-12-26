# Berlioz metadata contract

Berlioz 0.14.6 is the reference framework version. Each field below comes from actual generator output captured by `:test-host:hostTest` in `test-host/build/test-fixtures/root/` (`bzadmin_config.xml`, `bzadmin_services.xml`, `fixture_*.xml`), checked against the Berlioz serializers (`Service.writeTo`, `ListRuntimeServices`, `BerliozConfig.diagnosticSnapshot`, `ErrorHandlerServlet.diagnosticSnapshot`, `GetGlobalConfig`). Fields Berlioz does not report are listed as unavailable rather than guessed.

## Sensitivity

| Data | Risk | Handling |
| --- | --- | --- |
| Global property values | Secrets in configuration (e.g. `berlioz.control.key`) | Defence in depth, as the admin pages are expected behind authentication: `GetGlobalConfig` redacts by name (`Redaction.redact`: password, secret, key, token, auth…) before serialization. Verified: `berlioz.control.key` and `fixture.api-key` are `[REDACTED]` in `.src`, `.xml`, `.json` and HTML. |
| Generator parameter values in services | None by contract | Shown as declared . Parameters are static service configuration and must not hold secrets: static secrets belong in the global configuration, and dynamic values are URI references, not values. Name-based redaction would also hide ordinary parameters (`sort-key`, `author`…) that the page exists to diagnose. |
| Servlet and error handler configuration | Paths, init parameters | Berlioz snapshots are allowlists; stylesheet paths are only reported when safe (relative or classpath, no traversal). Used as is. |
| Option defaults | None (code constants) | `ListBerliozOptions` writes defaults only, never values. |
| JVM system properties (System page) | Secrets that hosts set on the command line, often without choosing the property name: program arguments in `sun.java.command`, credentials in URLs | Berlioz's `GetSystemProperties` (since 0.14.6) redacts by name and by value (see [system properties](#system-properties)), for every output format. Paths and user names stay visible to `VIEW`. |

`GetServices` (disk copy of `services.xml` files) is no longer used: it only shows filesystem files.

## Configuration page (`bzadmin-config`)

| Content | Generator | Field | UI |
| --- | --- | --- | --- |
| `global-config` | Berlioz `GetGlobalConfig` | `properties/@source` | mode file (`config-{mode}.*`): "Merged from the default configuration file, if any, and …"; default file: "Configured in …"; absent: "No global configuration file" |
| | | `properties/@load-status` (0.14.6): `pending`, `ready`, `reload-failed` (the last valid properties are kept and listed), `startup-failed` (every option has its default); `@loaded`, `@failed` (ISO 8601, `failed` only while failing) | Alert callout for `reload-failed` ("Berlioz keeps the last valid configuration") and `startup-failed`, with the time of the failure; "Loaded …" after the source |
| | | `properties/load-failure/@source`, `@line`, text (0.14.6): the file that failed, kept until the next successful load; `line` and the parser's message only when `berlioz.errors.detail` is not `minimal` | In the alert; without a line, "See the logs for the cause" |
| | | `property/@name`, `@value` (redacted) | Option value, or "Other properties" grouped by prefix |
| `berlioz-options` | Berlioz `ListBerliozOptions` | `option/@property`, `@type`, `@default`, `@deprecated` (version), `@removal`, `@description` | Every Berlioz option: configured value, with a `same as default` tag when it equals the default (booleans `true` or `false` in any case, other values identical, redacted values never), or `default` tag with the default (for `berlioz.errors.inline`, the value of `berlioz.errors.generator-catch` when configured, noted "From …"); `deprecated` tag (removed in 1.0: since 0.14.0, `berlioz.http.get-via-post`, `berlioz.errors.problem`, `berlioz.xml.header.version`; since 0.14.10, `berlioz.errors.generator-catch`, replaced by `berlioz.errors.inline`) |
| | (local catalog in `config.xsl`) | Description | One line per option, with markup, from the 0.14.5 `BerliozOption` documentation; an option missing from it (a later Berlioz) shows `option/@description` |
| `berlioz-config` | Berlioz `GetBerliozConfig` | `servlet/@name`, `@mappings`, `@media-type`, `@charset`, `@cache-control`, `@compression`, `@xslt-cache` | Servlets table |
| | | `servlet/@requires-control` (0.14.5) | `requires control` tag when `true` (other requests receive a 404) |
| | | `servlet[@initialised='false']` with `@name`, `@mappings` only (0.14.5: registered, not requested yet) | Listed after the initialised servlets with a `not initialised` tag |
| | | `stylesheet/@allocation` (`group`, `identity`…), `@source` (`filesystem`/`classpath`), `@path` (optional) | Stylesheet column |
| | | `fallback/@source`, `@path` (optional) | "Fallback: …" |
| | | `stylesheet/selection/@name` (`global`, group or service ID), `@source`, `@path` (optional) (0.14.5: selected so far) | List under the stylesheet |
| | | `xslt-processor/@factory`, `@vendor`, `@xslt-version`, `@product-name`, `@product-version` (0.14.5, `XsltProcessorInfo`) | Not shown (Application page: `GetApplicationSummary`) |
| | | `container/@server-info`, `@servlet-api` (0.14.5, with an initialised servlet) | Not shown (Application page: `GetApplicationSummary`) |
| `error-handler-config` | Berlioz `GetErrorHandlerConfig` | `servlet/@name`, `@mappings`, `@problem-xml`, `@detail` | Error handler table |
| | | `forward/@source`, `@extensions`, `@default-extension` | Forwarded extensions |
| | | `ignore/@extensions` | Ignored extensions |
| | | `stylesheet/@configured`, `@selected` | Stylesheet |

Unavailable:

- **Effective value and origin of global properties:** Berlioz reports configured properties and the option defaults, not the value it resolved or where it came from (file, deprecation alias, system property). The page shows "configured" or "default", nothing more.
- **Settings of servlets not yet initialised:** Berlioz only knows their registration (`BerliozXML`/`BerliozJSON` are lazy in kickstart) until their first request. The page says so.
- **Stylesheet path of filesystem allocations:** absolute paths such as `/xslt/html/{GROUP}.xsl` are withheld by Berlioz's safe-path rule.

### Redirects view

Content `redirect-filters` from bzadmin `GetRedirectFilters`, in the `bzadmin-config` service (not
cacheable). The [redirects contract](redirects.md) specifies the output; in summary:

| Field | Source | UI |
| --- | --- | --- |
| `filter/@type`, `@name`, `@config` | `ServletContext.getFilterRegistrations()`, by class name; the `config` init parameter as given | Panel per registration |
| `filter/@status` | `not-mapped`, `not-initialized` (no snapshot entry), or the snapshot's `no-config`, `not-loaded`, `loaded`, `failed` | Status tag and its meaning |
| `filter/@exists`, `@loaded`, `@reload-pending`, `@failure` | `RedirectFilter.diagnosticSnapshot()`, matched by type and filter name; `failure` is generic when `berlioz.errors.detail` is `minimal` | Meaning, "Loaded" row |
| `filter/@rules`, `@ignored`, `@limit` | The snapshot's `rule-count`, `ignored-count` and `limit` (2000 listed) | Rule count |
| `filter/mapping/@url-pattern`, `@servlet-name` | The registration's mappings | "Mapped to" |
| `rule/@position`, `@from`, `@to` (redacted by Berlioz), `@effect` (`301`, `302`, `307`, `308`, `forward`) | The snapshot's loaded and ignored rules, merged in file order; values cut at 2048 characters | Rules table, as text |
| `rule/warning/@code`, `@position`, `@reason` | `ignored-rule` (with Berlioz's reason), `duplicate-from` (with the earlier rule), `redirect-chain` and `redirect-loop` (with the rule the target matches first), `forwards-to-admin` | Tags |

Unavailable: the dispatcher types and order of the filters, which the Servlet API does not expose.

## Services page (`bzadmin-services`)

Content `runtime-services` from Berlioz `ListRuntimeServices` (`@Beta`; root element `live-services`):

| Field | Source | UI |
| --- | --- | --- |
| `live-services/@load-status` | `ServiceLoader.getLoadDiagnostics().status()`: `ready`, `pending`, `reload-failed`, `startup-failed` | Nothing when ready; alert callout otherwise ("Berlioz keeps running the last valid services" for `reload-failed`) |
| `live-services/@loaded`, `@failed`, `@retry-after` | ISO 8601, when known; `failed` and `retry-after` only while the last attempt has failed | Relative times: last load (Service configuration panel), failure and next attempt (alert) |
| `load-failure/@source`, `@line`, text | Cause of the last failed attempt, kept until the next successful load; `line` and the parser's message only when `berlioz.errors.detail` is not `minimal` | In the alert; without it, "See the logs for the cause" |
| `warning/@source`, `@line`, text | Warnings of the last successful load | Warning callout, except in the Lookup view |
| `source/@kind` (`classpath`, `filesystem`), `@name` | Service files of the last successful load, in load order; display names, never URLs | Service configuration panel (Services view), with the services each declares and replaces |
| `service/@id`, `@group`, `@method` | Registry, one element per method | Group sections, name, method. Ids repeat across methods and sources, so dialogs use generated ids |
| `service/@flags` | Optional | `tag` per flag |
| `service/@direct` | Only when `true` (`<handler>` services) | `direct` tag |
| `service/@cacheable`, `@cache-control` | Effective; `cache-control` only when cacheable | Cache column and dialog |
| `service/@supported` | Output types supported by all generators (`xml`, `json`) | Outputs column |
| `service/@source` | Display name of the file that declared the service | Dialog: "Declared in" |
| `service/overridden/@service`, `@source`, `@pattern` | Earlier declarations of the same method and pattern that the service replaced, in load order | `overrides` tag; dialog: Replaced declarations |
| `response-code/@use`, `@rule` | Effective rule | Dialog |
| `response-code/@origin` | Where the rule is declared: `service`, `group`, `service-config`, `default` | Dialog note |
| `url/@pattern` | Patterns mapped to the service | URLs |
| `generator/@class`, `@name`, `@target` (optional, absent for direct), `@type` (`xml`, `generator`…), `@cacheable`, `@affect-status`, `@supported` | Per generator | Generator tables (dialog, tree), by-generator view |
| `generator/parameter/@name`, `@value` | As declared | Parameters column |

The Type column shows `generator/@type` as Berlioz reports it: `generator`, `xml`, `json`, `xml-json`, `raw`, `content` (`ContentGenerator`) or `custom`. `content` is followed by a neutral `legacy` tag (`class="tag"`, not `tag warning`), whose title names the typed interfaces to use instead: Berlioz keeps `ContentGenerator` for backward compatibility, without a deprecation or a removal version, so it is not tagged `deprecated`; if Berlioz deprecates it, the tag becomes a warning with its removal version, as for the options. When any generator class implements it, the key metrics have a Legacy metric after Generators: the number of those classes, of all the classes, and how many are in the host's package (`in [app]`) when `berlioz.admin.app-package` is set; there is no metric otherwise. Neither bzadmin nor Berlioz 0.14.10 has a `ContentGenerator` of its own, so only the host's or a library's generators are tagged. Tested by `MetadataXsltTest`.

The Lookup view separates the request form ("Find a service") from the result panel. A match labels the HTTP method, checked path, matched URL pattern and selected service, followed by extracted URI parameters (or an explicit absence) and service details. Expandable help explains URL normalization and the distinction between routing and executing the service. The matching generator reports the selected route, not competing candidates or precedence diagnostics.

Unavailable:

- **Provenance of cache control** (service, group, configuration or default): Berlioz serializes the effective value only; the dialog says so. The response-code rule has its origin since 0.14.5.

### Generator names

Generator names share a presentation across service dialogs, tree and lookup tables, and application statistics. In a known package (Berlioz, bzadmin, bzindex, Bastille, Flint, Bridge, EHCache, Hibernate and the host's `[app]`), the package root is replaced by `[origin]` and the rest of the name is kept, subpackages included (`[berlioz].generator.GetXMLFile`, `[app].catalog.ListItems`), as the Logs page does for loggers, so two classes never share a name. The origin is accent-colored, and a class-name button opens a native popover containing the selectable full class name. The popover stays outside table layout, supports Escape and outside-click dismissal, and includes a Close button. Unknown packages remain fully qualified. Origins describe namespaces, not verified JAR provenance. Guarded Berlioz generators are displayed as the delegated Berlioz class. Sorting and grouping retain the full normalized class identity. In the Generators view, headings show the simple class name and service count, with the origin and full package in smaller text alongside, wrapping below when necessary.

The host's main package root, the global property `berlioz.admin.app-package` (such as `com.example.shop`), is a known package labelled `[app]`, in its own colour (`origin-app`; bzindex also has its own, `origin-bzindex`). The same aliases abbreviate the loggers of the Logs page (the Recent view, the loggers, turbo filters and status messages of the Configuration view) as `<abbr title="package">[origin]</abbr>` followed by the rest of the name, subpackages included (`[app].web.Checkout`), with the full name in the cell's title. A class belongs to a package at a segment boundary only (`com.example.shopping` is not in `com.example.shop`); when several known packages contain it, the longest wins, and the host's on a tie, so a root of `org.pageseeder` leaves `[berlioz]` and `[bzadmin]` as they are. The value is trimmed and must be a Java package name (identifiers separated by dots); any other value is treated as not set. `GetApplicationPackage` (content `application-package`, `VIEW`, cacheable: its ETag is its output) reports `<application-package root="…"/>`, or `invalid="true"` without the value, or nothing; it is in every service whose page abbreviates class names, including those that Refresh and the filters load (`bzadmin-logs-recent`, `bzadmin-application-statistics`, `bzadmin-services-lookup`). The stylesheets read it in `$bzadmin-app-package` (`_functions.xsl`: `f:known-package`, `f:package-origin`), and a page without it shows no `[app]`.


## Application page (`bzadmin-application`)

Content `summary` from bzadmin `GetApplicationSummary` (like `GetGeneratorStatistics` since Berlioz 0.14.5, it has JSON output, as on `/bzadmin/application.json`):

| Field | Source | UI |
| --- | --- | --- |
| `application-summary/@mode` | `GlobalSettings.getMode()` | `mode` tag |
| `component[@name='bzadmin']/@version` | `org/pageseeder/bzadmin/bzadmin.properties` (`@VERSION@` replaced by `processResources`) | "Unknown" when absent |
| `component[@name='berlioz']/@version` | `GlobalSettings.getVersion()` (JAR manifest; `unknown` → absent) | |
| `component[@name='java']/@version`, `@product`, `@vendor` | `Runtime.version()`, `java.vm.name`, `java.vendor` | |
| `component[@name='xslt']/@factory`, `@product`, `@version`, `@vendor`, `@xslt-version` | Berlioz `XsltProcessorInfo.current()`: the factory Berlioz uses and the processor's `xsl:product-name`, `xsl:product-version`, `xsl:vendor`, `xsl:version` (Saxon: `SAXON`, `HE 12.10`, `Saxonica`, `3.0`; the JDK processor only has the factory) | "SAXON HE 12.10 (Saxonica)" and an `XSLT 3.0` tag; absent component: "None" |
| `component[@name='container']/@product`, `@servlet-api` | `Environment.getServerInfo()`, `getServletApiVersion()` of the request (0.14.5) | Absent: "Unknown: the container does not identify itself to Berlioz" |
| `component[@name='container']/@welcome-servlets`, `@redirect-welcome` | Jetty's default servlet only (the [default servlet](security.md#container-servlets) is `jetty`): `welcomeServlets` (`true`, `false` or `exact`) and `redirectWelcome` (boolean), each from the context parameter `org.eclipse.jetty.servlet.Default.<name>` when set, otherwise the servlet's parameter, otherwise Jetty's default (`false`), parsed as Jetty does. Berlioz Kickstart's web fragment sets `welcomeServlets` to `true`. Behavior, not security: `welcome-servlets` says whether a folder whose welcome file (`index.html`) is not a file goes to the servlet mapped to that name (Berlioz), with `exact` only for an exact mapping, not `*.html`; `redirect-welcome` whether the default servlet redirects to the welcome file rather than forwarding to it. Absent for other default servlets or without the servlet context | In the Servlet container row: "Welcome files: static files only", "also from servlets" or "also from servlets with an exact mapping", then ", by redirect" or ", by forward" |
| `logging/@backend`, `@recent-events`, `@log-files` | `LoggingBackends`; `berlioz.admin.logs` set → `property`, else `backend` | |
| `logging/@configuration` | The verdict of the [logging configuration](logging-configuration.md#verdict): `writing`, `problems`, `not-writing`, `unsupported`, `unavailable`; never a path, name or message | `writing`: green tick; `problems` and `not-writing`: warning, linking to the Configuration view of the Logs page; others neutral |
| `cache-provider/@id`, `@label`, `@managers` (or `@failed`) | `CacheRegistry.global().providers()` | None: "No cache library detected" |
| `access/@roles`, `@fallback-login` | Whether `berlioz.admin.role.*` / `berlioz.admin.username` are set (never their values) | Sources of access |
| `access/@ceiling`, `@ceiling-source`, `@permission` | `AccessCeiling.current()`: `off`, `view` or `operate`, and `default`, `configured` or `invalid` (never the invalid value; absent before Berlioz is set up); the permission of this request within the ceiling, `view` or `operate` | Access ceiling row: the value, where it comes from, and what this request can do |
| `status/@services`, `@configuration`, `@properties`, `@xslt-cache` | `ServiceLoader.getLoadStatus()`; `GlobalSettings.getLoadDiagnostics().status()` (`pending`, `ready`, `reload-failed`, `startup-failed`), or `none` when ready without a configuration file (Berlioz 0.14.6; was `none`, `empty`, `loaded`); the property count | Application status: warning for `reload-failed` and `startup-failed` |

The Overview presents Mode, Services, Configuration and Berlioz version as key metrics above runtime components and detected integrations. Native info popovers explain each metric and link to Services, Configuration and Logs. Services ready and configuration loaded have green ticks (loaded does not mean validated). Failed service loads and empty configuration have warning icons and styling; pending services, absent configuration and unavailable versions remain neutral; empty configuration remains explicitly ambiguous. Runtime factory classes are expandable. Integrations use a two-column table with row headings for Logs, Caches, XSLT and Access. Summaries link to Logs and Caches, and XSLT cache settings are shown on the XSLT page. Access mechanisms remain in expandable help and do not claim to identify the mechanism that authorised the request.

Sensitivity: versions and names only; no path, environment variable, role name, user name or configured value.

The Performance (`view=performance`; `statistics`, its name before the split, still selects it) and Status codes (`view=status-codes`) views show content `statistics` from Berlioz `GetGeneratorStatistics`: per generator, `statistic/@count`, the ETag and process times in microseconds (`@min-*`, `@max-*`, `@avg-*`, `@avg-last-*`) and `status`, with one attribute per `ContentStatus` the generator returned, named after the enum in lower case (`not_found`) and without its code. `application.xsl` maps every `ContentStatus` of Berlioz 0.14.6 to its code (`$bzadmin-statuses`, checked against the enum by `DiagnosticsXsltTest`); classes are `code idiv 100`. Server errors are any 5xx and client errors any 4xx; a row is highlighted when slow or with any 5xx. Each view has its own key metrics after the generator calls: Performance, the average time of all calls (from `@total-process` and `@total-etag`, or the average times the calls without them), the slowest generator and the generators over 100 ms on average; Status codes, the client errors and the server errors (each with its share of the calls and most frequent code) and the generators that returned errors (the one with the highest error rate). `statistics/@since` (start or last reset) is shown next to Reset, as a time if today; Refresh replaces it (`#statistics-since`). Performance: the times in microseconds, the share of time (`@total-etag` + `@total-process`, or the averages times the calls, over the sum for every generator, also when the rows are filtered by package) with a bar, a bar of the classes of statuses (2xx–5xx, in the colours of the log views, each at least 6% wide so that rare errors are seen, under the error rate, 4xx and 5xx together, when there are errors; the counts are its tooltip and text alternative; sorted by the share of 5xx, then of 4xx; a button that opens one popover shared by every row, `#statistics-statuses`, which `bzadmin-application.js` fills from its `data-statuses`, `200 OK=9998,404 Not Found=2`, with a donut of the classes and a table of the codes), then the calls. Status codes: first the calls by status of the rows shown (`#statistics-status-overview`, replaced by Refresh and the package filter), a donut of the classes, then one for each class with its codes in shades of its colour, the most common first and at most six (the sixth the other codes together), a grey ring for a class without any call; shares have two decimals under 1% and never round to 0% or 100% (`f:status-share`, `formatShare`). Then the table: for each class, the likely codes (200, 301, 302, 400, 404, 500: `@always`) and any other code a generator returned, then the total of the class, whether or not it is zero; the calls last. The table's `data-columns` lists its columns: Refresh replaces only the rows and totals, keeping the sort, unless the columns changed (a code returned for the first time), when it replaces the table.

The `package` parameter filters the rows of both views to the generators of a Java package and its subpackages, by the package of the class as it is shown (the package of `org.pageseeder.bzadmin.guard.berlioz.generator.GetGlobalConfig` is `org.pageseeder.berlioz.generator`, so `org.pageseeder` includes it, but not `org.page`); generators in the default package cannot be selected. The table, its totals and the codes of the Status codes columns cover the rows shown; the key metrics always cover every generator. While the rows are filtered, `#statistics-scope`, a status in the filter panel, says how many generators are shown, of all of them, and that the key metrics include all (“Showing 2 of 4 generators. Key metrics include all.”); it is present but `hidden` otherwise, and the script updates its text and visibility in place, so that the change is announced. The filter (`#statistics-filter`, in a panel) is a GET form of the Application page with the view as a hidden field and a Filter button, which works without script. Its options are the package of every generator and the packages above it, except those that only name a domain suffix (one segment such as `org` or `com`, or a two-letter country code followed by `ac`, `co`, `com`, `edu`, `gov`, `govt`, `net` or `org`, such as `au.com` or `nz.co`), sorted so that each package follows the one above it, with their number of generators, subpackages included; and the selected package even when no generator is in it (after a reset). `bzadmin-application.js` hides the button and applies the filter in place as soon as a package is selected, the last selection only: it loads the statistics with the package, replaces the parts as Refresh does and the options of the list (not the list, which may have the focus), then adds the package to Refresh (whose `data-href` carries it from the page) and to the address.

## System page (`bzadmin-system`)

Content `system-summary` from bzadmin `GetSystemSummary`, Java 11 `java.lang.management` only. Units: bytes, milliseconds, loads as a fraction from 0 to 1 (shown as %); a value the JVM does not provide is absent, never zero.

| Field | Source | Absent when |
| --- | --- | --- |
| `@processors` | `OperatingSystemMXBean.getAvailableProcessors()` | — |
| `runtime/@start`, `@uptime-ms` | `RuntimeMXBean` | — |
| `runtime/@load-average` | `getSystemLoadAverage()` | negative (Windows) |
| `cpu/@process-load`, `@system-load`, `@process-time-ms` | Attributes `ProcessCpuLoad`, `CpuLoad` (Java 14+) then `SystemCpuLoad`, `ProcessCpuTime` (ns) of `java.lang:type=OperatingSystem`, read through the MBean server (`OptionalMetrics`: no `com.sun.management` linkage) | missing, unreadable, negative or NaN; no `cpu` element when none |
| `memory-area[@type]/@init`, `@used`, `@committed`, `@max` | `MemoryMXBean` heap and non-heap | `init`/`max` undefined (-1): "Undefined" |
| `memory-pool/@name`, `@type`, usage, `@peak-used` | `MemoryPoolMXBean` (valid pools only) | as above |
| `garbage-collector/@name`, `@collections`, `@time-ms`, `@pools` | `GarbageCollectorMXBean` (valid only) | -1: "Not available" |
| `threads/@live`, `@daemon`, `@peak`, `@started`, a count per `Thread.State` | `ThreadMXBean`; states from `getThreadInfo(ids, 0)` (no stack) | — |

The thread list is no longer part of the page: it loads on demand ("Show threads", `/bzadmin/system/threads`), from the overlay's `ListThreads` (it replaced Berlioz's, with the same `thread` attributes): per thread, the real thread group, `in-native`, `deadlocked`, `blocked-count`, `waited-count`, `allocated-bytes` (JDK-specific `getThreadAllocatedBytes`, invoked by name on the threading MBean), `times` (nanoseconds, only when thread CPU time is enabled; never enabled by bzadmin), `lock` (with its owner), `activity` (the top non-JDK frame) and `origin` (`ThreadOrigin`: `component` from the JVM's names or groups, the bottom non-JDK frame, the name, or the context class loader, as `basis`; `role` acceptor, selector, request, idle, running or internal; `loader`). It reads every stack to classify them but writes none (2000 threads at most). One thread with its stack (256 frames, the monitors each frame holds, the synchronizers held): the overlay's `GetThreadInfo` (`/bzadmin/system/thread?id=`; 400 without a valid ID, 404 for a thread that ended), shown in a dialog. The page computes the CPU share of one processor and the allocation rate of each thread between refreshes (`frontend/src/js/lib/threads.js`). The live polls are handler services (`<handler>`: the output of the generator only, `<runtime>` or `<cpu-sample>`, without the envelope or XSLT, whatever the extension): memory from `GetRuntimeInfo` (`/bzadmin/api/system/runtime`), CPU from `GetCpuSample` (`/bzadmin/api/system/cpu`). The live CPU poll uses Berlioz's `GetCpuSample` (from 0.14.5, first written in the overlay) instead of `GetCPUTime` (deprecated in 0.14.5), which slept 100 ms per request on a request thread, measured only that window of each second, truncated to whole percents of one core and summed the CPU time of the live threads only (so mostly 0): `<cpu-sample>` has cumulative counters, and the page computes the usage between successive samples (`frontend/src/js/lib/cpu.js`); while the chart runs, the CPU table shows the latest values.

| Field | Source | Unavailable |
| --- | --- | --- |
| `cpu-sample/@processors`, `@uptime-ms` | `OperatingSystemMXBean.getAvailableProcessors()`, `RuntimeMXBean.getUptime()` | — |
| `@process-time-ns` | `ProcessCpuTime` (read through the MBean server, like `OptionalMetrics`); process share = Δ / (Δuptime × processors) | absent |
| `@gc-time-ms` | sum of `GarbageCollectorMXBean.getCollectionTime()` (elapsed, not CPU time); GC share = Δ / Δuptime | absent when no collector reports it |
| `@system-load` | `CpuLoad`, `SystemCpuLoad` before Java 14 (not cumulative) | absent |
| `@load-average` | `OperatingSystemMXBean.getSystemLoadAverage()` | absent (Windows) |

### Storage

Content `storage` from bzadmin `GetStorageInfo` (Storage view, `?view=storage`): the volumes the application writes to, each once, with the roles of the locations on it, then the roles not on a volume. Sizes in bytes; no path or device name.

| Field | Source | Absent when |
| --- | --- | --- |
| `volume/location/@role` | `application` (`Environment.getPublicFolder()`), `appdata` (`GlobalSettings.getAppData()`), `logs` (`LogFiles` sources: `berlioz.admin.logs`, else the logback file appenders), `temp` (`java.io.tmpdir`); locations on the same `FileStore` (of the real path) share a volume, each role once | — |
| `volume/@type` | `FileStore.type()` | empty |
| `volume/@total` | `getTotalSpace()` | 0, 1 EiB or more, or less than the usable or free space |
| `volume/@usable` | `getUsableSpace()`: what the JVM can write; the key metric and the warning | negative or 1 EiB or more |
| `volume/@free` | `getUnallocatedSpace()`, with the space reserved for the system | as `usable` |
| `location/@role`, `@status` | A role not on a volume: `not-configured` (no app data folder, no `java.io.tmpdir`), `unknown` (no log sources), `unavailable` (missing or unreadable) | — |

In JSON, `volumes` and `locations` are arrays (each volume with its `locations`). Berlioz's `GetFileSystemInfo` (`filesystem`) is still used for the sizes of the public and private files, on demand; its `free-space` and `total-space` (of the public folder, without the reserved space) are no longer shown.

### System properties

Content `sysproperties` from Berlioz's `GetSystemProperties` (`@Beta`), through the guard delegate `org.pageseeder.bzadmin.guard.berlioz.system.GetSystemProperties`: `system/property/@name`, `@value`, sorted by name, string entries only. Since Berlioz 0.14.6, each value is redacted (`Redaction.redact`, and `sun.java.command` on its own) by these rules:

| Rule | Example value | Output |
| --- | --- | --- |
| Sensitive name (`Redaction.isSensitiveName`: password, secret, key, token, auth…) | `db.password=s3cret` | `[REDACTED]` |
| `sun.java.command`: the main class (a first word that is a class or module name), or else the JAR path up to `.jar` followed by whitespace or the end, or else the first word, without the program arguments | `com.example.Main --password s3cret` | `com.example.Main [REDACTED]` |
| User information of a URL anywhere in the value (after `//`, up to the last `@` before `/`, `?`, `#` or whitespace): the password, or the whole user information without `:` | `jdbc:postgresql://app:s3cret@db/app` | `jdbc:postgresql://app:[REDACTED]@db/app` |
| The value of a parameter with a sensitive name, after `?`, `&`, `;`, whitespace or at the start of the value | `jdbc:mysql://db/app?user=app&password=s3cret`, `host=db password=s3cret` | `…?user=app&password=[REDACTED]`, `host=db password=[REDACTED]` |

The redacted parts of a value (`[REDACTED]`) are in bold red on the page (`f:redacted`, as on the Config page), and the values with one are counted in the key metric. Paths (`java.class.path`, `user.dir`, `java.io.tmpdir`…) and user names (`user.name`, `user.home`) are not redacted: `VIEW` is an administrator's permission, and they are what classpath and installation problems are diagnosed with. Other pages show paths on the same basis (log directories, cache disk stores). The global configuration (Config page) is redacted by the same rules (`GetGlobalConfig`, since Berlioz 0.14.6).

Limits: a secret in a value that matches none of these rules is shown (the guidance is the same as for logs: do not pass secrets as system property values without a sensitive name). JVM options are not exposed, only the properties they set.

## Supported framework version

Berlioz 0.14.7 is the reference and minimum version. Recheck these contracts before claiming compatibility with Berlioz 1.0.

- **APIs of 0.14.5 in use:** `ReloadScope` and `ControlParameter` (`AdminFilter`: scoped `berlioz-reload`, deprecated aliases rejected), `ReloadScope.HEADER` (the frontend reports the scopes applied), `StylesheetLocation.select`, `countClasspathCopies` and `resolveApplicationClassLoader`, `XsltResolvers.locate`, `XsltProcessorInfo.current()`, `Environment.getServerInfo()` and `getServletApiVersion()`; the generators `ListBerliozOptions`, `GetCpuSample`, and `GetGeneratorStatistics` as a `Generator`. `ControlNetwork.matches` is not used: the plain-HTTP fallback login needs a direct loopback request (`AdminFilter.isLoopback`), not the configured control network.
- **Captured output:** the metadata fixtures `fixtures/config.xml`, `services.xml` and `services-reload-failed.xml` are copied from the 0.14.5 captures of `:test-host:hostTest` (`test-host/build/test-fixtures/root/`, written by `BerliozHost`: `bzadmin_config.xml`, `bzadmin_services.xml`, `bzadmin_services_view_reload-failed.xml`). The `global-config` content of `config.xml` is from a 0.14.6 release candidate capture, with `load-status` and `loaded` (the rest of the page is unchanged). `services-lookup.xml` (0.14.4) and `config-global-only.xml` are older: the host tests capture no successful lookup of `/bzadmin/config`.
- **Deprecated generators:** none used. `GetLiveServices` (alias of `ListRuntimeServices`) and `GetCPUTime` (replaced by `GetCpuSample`) are deprecated for removal in 1.0, as are the control parameters `reload-services`, `clear-xsl-cache` and `reset-etags`, which `AdminFilter` rejects.
- **`@Beta` generators in use:** `ListRuntimeServices`, `GetMatchingService`, `GetRuntimeInfo`, `GetFileSystemInfo`, `ListLibraries`, `GetCpuSample`, `GetSystemProperties`; their schemas may change before 1.0.
- **APIs of 0.14.6 in use:** `GlobalSettings.getLoadDiagnostics()` and the load status of `GetGlobalConfig` (Application summary, Config page, `GetBerliozControl/@configuration` after a reload); the redaction by value of `GetSystemProperties` (the System page); `RedirectFilter.diagnosticSnapshot()` (the Redirects view), read through `ConfigurationSnapshot.entries()`, whose maps use the names of its documented output; `AppInitializer.loggingSnapshot()` (the Configuration view of the Logs page), read through `fields()`; `Redaction.redactValue` (logback status messages).
- **Thread diagnostics:** Berlioz's `ListThreads` and `GetThreadInfo` report the contention details since 0.14.5, but the overlay keeps its own (`ListThreads`, `GetThreadInfo`, `ThreadDetails`) for the origin and activity of each thread; Berlioz's `Threads` and `OptionalMetrics` helpers are package-private, so the overlay keeps its own `OptionalMetrics` (making them public was [rejected](berlioz-proposals.md#rejected)).

Missing upstream (to propose for Berlioz 1.0, as tracked in the roadmap): provenance of effective values; a stable `ListRuntimeServices` schema. The rules loaded by the redirect filters, reloads that reach every filter, and whether a configuration reload failed (`GetGlobalConfig/@load-status`) are used since Berlioz 0.14.6. These and other proposals are explained in the [proposals for Berlioz](berlioz-proposals.md).

## Legacy WAR overlay

WAR overlays are not supported: a WAR overlay cannot add classes, so it could not run the guarded generators. The Config page now expects the options.
