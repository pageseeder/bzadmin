# Release notes

Version `0.14.0` is the first public release. Earlier versions were internal or development candidates.

## Unreleased

Changes on the development branch for 0.14.3.

The Storage view of the System page shows how full each volume is, for all its contents, so that its meters fill up
like those of the CPU and memory: `95% full`, with the space left beneath. The Storage panel has a Full column, and
the usable space no longer carries a percentage.

The System page’s CPU and memory charts now draw smooth lines with a gradient underneath.
A red dot marks each available current value. Missing readings leave gaps.

The pie charts of thread states, on the System page, and of request status, in the Requests view, are now donuts, with
the total in the middle. Pointing at a slice, or at a bar of the bar charts, fades the others. When all the requests are
in one class of status, such as with the filter `4xx`, the status chart shows its codes instead: the most common in
shades of the colour of the class, and the rest together.

The Performance view of the Application page shows the share of time that each generator takes, over all its calls, with
a bar. Sort by it to find what costs the most: often a fast generator called many times rather than the slowest one.
A coloured bar shows the classes of statuses of each generator, instead of four columns of counts.

The page of a cache that counts hits and misses has a live chart of its hit ratio in Recent activity, for up to
10 minutes: it shows a drop after the cache is cleared, or the ratio rising as it fills. A time without requests is a gap.

The Recent view of the Logs page has a chart of the events kept, over time and by level, so that a burst of errors stands
out. It follows the filters.

The Recent view of the Logs page has an option to show only warnings and errors. It combines with the
text filter, stays in effect after Refresh and is kept in the address (`?level=warn`).

Raw logs show the prefix of the startup and shutdown messages of Berlioz (`[BERLIOZ_INIT]`…) in pink. These
messages no longer take the colour of an error or warning logged before them.

Raw logs have a text size option (Default, Smaller, Smallest) and a full width option, so that fewer lines wrap
on large screens. The browser remembers both.

In the Requests view of the Logs page, the Path and Referrer filters accept an asterisk at the start as well as at
the end: `*.php` shows the requests for a file extension, and `*login*` those with the text anywhere in the path.

The Requests view can analyse larger files: the global property `berlioz.admin.logs.analysis-limit` sets how much it reads,
in MiB, up to 1024 (128 by default). Archives now have this limit for their compressed data too, instead of 16 MiB. The XML
and JSON have the limit as `limit`, and the largest one as `limit-max`. At most two analyses run at the same time, so
that they never block the Files view. See [request logs](../guides/configuration.md#request-logs).

Beta: a Trends view on the Logs page (`/bzadmin/logs/trends`) shows days of a daily request log, from midnight: a button for
each of the last 14 days selects them. Its requests as a rate an hour, by 5 to 30 minutes, in all or of one class of status, and its active
clients by hour are lines, of each day and their average when several are selected, with the busiest and quietest hours. `/bzadmin/logs/trends/file?id=…`
(XML or JSON) gives the summary it is made from: its requests
in 5-minute buckets, by class of status, with bytes and robots, and an estimate of the active clients of each hour (distinct
address and User Agent, robots excluded), as sketches that can be combined across hours and files. It reads up to 1 GiB
of a file, and keeps summaries in memory (8 MiB at most) so that a file is read again only when it changes. The view and
the output may change in 0.14.4. See [request trends](../design/log-trends.md#file-summary).

In Addresses and Ranges of the Requests view, loopback, private, link-local and shared (carrier-grade NAT, Tailscale)
addresses are muted and tagged with their scope. Your own address is tagged "you" when the log is of today and the
address can be relied on behind a proxy. Each address has a button to copy it, for example to look it up elsewhere.
In Paths, each path shown whole has a button to copy its URL on the current host.

Referrer hosts of the Requests view count empty referrers (`""`) separately from those that are not URLs. In the XML
and JSON, they are in the new `empty` count and no longer in `not-url`.

The Security view of the Application page has logging checks. With logback 1.5 or later: whether log files are
limited (rolled, and their archives deleted), whether they are in the web application where the container can serve
them, whether the audit log records every operation, and whether the root logger is at `DEBUG` or `TRACE`. It also says
how to check the retention of the container's request log. The Configuration view of the Logs page shows the retention of
each file appender. See [security checks](../guides/security.md#logging).

Its Test from outside section also has commands to check that plain HTTP redirects to HTTPS and that the proxy refuses
admin pages, a testssl.sh command for the TLS configuration of a site on a private network, and a link to Internet.nl
for the domain (DNSSEC, CAA, IPv6 and email). See [test from outside](../guides/security.md#test-from-outside).

The Services page tags generators that implement `ContentGenerator` as `legacy`, and counts their classes in a key
metric, with how many are in the host's package when `berlioz.admin.app-package` is set. Berlioz keeps the interface
for backward compatibility: nothing needs to change.

Shortened generator names keep their subpackages, as in `[app].catalog.ListItems` instead of `[app].ListItems`, so that
classes with the same name in different packages can be told apart.

The tooltips of relative times, such as `3 mins ago` in the Logs and Files pages, give the date and time in the time zone
of the server, with its offset. They were in UTC, without saying so.

Options that apply at once, such as Hide idle threads or Full width, are shown as switches instead of checkboxes.

Select boxes are as high as text inputs, in Safari too.

Icons are consistent across pages: Refresh, which only reads the view again, no longer has the same icon as the buttons
that reload the configuration, services or redirect rules, and resets of statistics and ETags have their own. Removing
a cache key that does not exist is no longer shown as a success.

Keyboard and accessibility fixes in admin pages:

- The keyboard focus is no longer lost after reloading the configuration, services or redirect rules, resetting the
  ETags, clearing the XSLT cache, refreshing the System page, removing a cache entry, or opening and analysing log files.
  It stays on the control, or moves to the new content when the control is gone.
- The links to the views of the Application, Config, Services and System pages open in a new tab or window with a
  modifier key, as other links do.
- Screen readers announce the view shown and the results of operations.
- The focus ring is visible on the header and on dark table headings and dialog headers, and is no longer cut off
  around the sort buttons. The switches of the Requests view, such as Linear and Log, now have one.
- Pages no longer scroll sideways at a width of 320 pixels, or at 400% zoom: the Security, Login, Recent, Requests and
  XSLT source and documentation views did.
- Links in running text are underlined, the address in the header has more contrast, the links of the folder trees are
  larger targets, and the panels of the Logs page have second-level headings.

Jetty 12's EE 8 environment, on Java 17, is now the reference container: the packaged-host and staged-host tests,
and release qualification, run on Jetty 12.1. They also run on Jetty 10 and Tomcat 9 on Java 11, which remains the
overlay's minimum: the overlay is still compiled for Java 11, and hosts on Jetty 10 or Tomcat 9 are still supported.
Jetty 12 reads `WEB-INF/jetty-ee8-env.xml` in place of `jetty-env.xml`, and cannot apply a `jetty-env.xml` written
for Jetty 10 (`org.eclipse.jetty.webapp.WebAppContext`): the application then fails to start. A host deployed on both
can keep the two files.

On Jetty 12, a POST refused by the admin filter (401, 403 or 404) could get a network error instead of the refusal
when its body arrived after the headers: Jetty 12 answers without reading the body, then resets the connection when
the body arrives. The filter now reads and discards the body of a refused request, up to 64 KiB, before answering.

The test host runs Berlioz 0.14.10, the latest; the overlay still requires 0.14.7. Hosts that upgrade Berlioz to
0.14.9 or later get two fixes of its error pages. On Tomcat, values posted to an admin operation without credentials are no
longer sent back in the XML header of the container's 401 error page (the [known limitation of
0.14.2](0.14.2.md#known-limitations)). On Jetty 12, a POST sent with `Expect: 100-continue` and refused by the
container or a servlet gets the status of the error, instead of 500 with a stack trace in the log. See [fixed in
Berlioz 0.14.9](../design/berlioz-proposals.md#fixed-in-berlioz-0149).

With Berlioz 0.14.10, the Configuration page explains `berlioz.errors.inline` and marks `berlioz.errors.generator-catch`,
its former name, as deprecated (removed in Berlioz 1.0). When only the former name is configured, its value is shown as
the default of the new one, with where it comes from.

An admin operation declared as a container error page does not run, even for an administrator. The [known
limitations of 0.14.1](0.14.1.md#known-limitations), which 0.14.2 refers to, still said that it could: with the
Berlioz version the overlay requires, the service of an error page is looked up as GET, and operations are POST only.
Tests now check it. Using admin URLs as error pages is still not recommended.

## 0.14.2

See the [release notes](0.14.2.md). Released 12 December 2026, requiring Berlioz 0.14.7: an access ceiling by
mode (`berlioz.admin.access`), a Security view on the Application page with container checks and tests from
outside, a Requests view analysing request logs, compressed log files, a text filter for recent events, the
size of log files by date, filters for generator statistics and threads, the host's package labelled `[app]`,
storage by volume, cache warnings at a glance and links between stylesheets.

## 0.14.1

See the [release notes](0.14.1.md). Released 18 November 2026, requiring Berlioz 0.14.6: a Redirects tab for
Berlioz's redirect and relocation filters, a logging configuration view, EHCache 3 statistics, fallback
login throttling, admin operations under the internal API `/bzadmin/api/`, operations with Berlioz mapped
by prefix, support for development proxies, an XML stylesheet that avoids Kickstart's fallback warning,
tests on Java 17, 21 and 25 and Tomcat 9, and interface refinements. Hosts or proxies that name admin
operation URLs must update them.

## 0.14.0

See the [stable release notes](0.14.0.md) for features, upgrade requirements and known limitations.
This release promotes the JAR-overlay beta series to stable distribution. Changes since
`0.14.0-beta.2` are source/documentation attribution cleanup, the PageSeeder XSLT helper namespace,
stable version and bundle metadata, and a Caffeine test-fixture timing fix; no new administration features are introduced.

## 0.14.0-beta.2

Historical development candidate. Upgrading from `0.14.0-beta.1` requires Berlioz 0.14.5.

- Requires Berlioz 0.14.5. The admin pages use its scoped `berlioz-reload`, service load diagnostics (sources, warnings, failure and retry, declaring source and overrides, response-code origin), servlet and stylesheet selection diagnostics, option catalog, thread contention details and non-blocking CPU sample. Reload buttons report the scopes Berlioz applied (`X-Berlioz-Reload`). The System page has a Properties view, with the values of sensitive names redacted.

- PSML browsing uses a shared context path, folder tree and selected-content panels, with document source in a full-width panel below.

- Generator names use consistent compact library labels, with keyboard-accessible popovers for full class names that leave table and dialog sizes unchanged. The Generators view separates class names from smaller package labels.

- Clarified navigation names and service-dialog titles, removed excessive table landmarks, and corrected uptime and system-help markup. Scrollable table groups enter the tab order only while needed.

- Admin pages reflow at narrow widths, with keyboard-scrollable data tables and stronger muted-text contrast. XSLT documentation links use unique anchors, move keyboard focus to their destination, and remain available without JavaScript.

- The live CPU and memory charts poll `/bzadmin/system/cpu/sample` and `/bzadmin/system/runtime/sample`, and the recent cache rates `/bzadmin/cache/info/sample`, which return the generator's output only, without the page envelope or an XSLT transformation.

- Changing the configured fallback admin username now rejects previously cached credentials for the old username, even when the configured password stays the same.

- Native Caffeine 3 caches appear on the Cache page once the host registers them with `CaffeineCaches.register`. EHCache 2.11.1 is supported.

- The XSLT documentation shows global parameters and variables in their own sections, with navigation links, and identifies those whose value is set by content. Template priorities are computed correctly for patterns with several alternatives.

- The System page shows OS, Java and encoding details, warns when the default encoding is not UTF-8, and reports how many property values were redacted.

- Admin pages have a "Skip to content" link, mark the current navigation link, clear resolved messages, and use accessible labels and popovers in place of tooltips for unavailable values, metric definitions and thread names. The Application summary is reorganised into metrics, runtime and integrations, and the theme colours were refined in light and dark modes.

## JAR-overlay beta series

The beta series replaces the WAR overlay with a JAR, requires Berlioz 0.14.5 (0.14.4 up to `0.14.0-beta.1`), and denies administration until the host explicitly grants access. The host owns runtime providers; Bastille and Cobble are not runtime dependencies.

The interface provides configuration and service inspection, optional cache administration, read-only PSML browsing, bounded log reading, source-level XSLT documentation and application/JVM diagnostics.

See [installation](../getting-started.md), [upgrading and rollback](../guides/upgrading.md), [compatibility](../design/build-contract.md) and the [roadmap](../../ROADMAP.md).

Future release notes should identify the released version, user-visible changes, breaking changes, upgrade requirements and known limitations. Qualification reports and execution journals are maintained separately from public release notes.
