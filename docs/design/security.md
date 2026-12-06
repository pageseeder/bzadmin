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

The generator decides the result of each check and writes its facts; the stylesheet owns the wording and the links. Checks appear in this order. Under "Result", "Dev." means `development`.

| Check (`@id`) | Facts | Result |
| --- | --- | --- |
| `environment` | `value` (`development`, `production` or absent), `source` (`default`, `configured`, `invalid`) | `attention` for an invalid value, otherwise `observed` |
| `access-ceiling` | `ceiling`, `source` (as on the Overview) | `observed`. The page is only visible under `view` or `operate` |
| `admin-mappings` | `berlioz` (`extension`, `prefix` or `none`, from the servlet mappings), `servlet-problem` (`true` when the mappings prevent the admin pages from running, as `InstallationCheck` warns at startup), `filter` (`declared`, `not-declared`), `uncovered` (the admin roots that the filter's URL patterns do not cover, from `InstallationCheck.filterProblems`), `by-servlet-name` (`true` when the filter is mapped to servlets by name) | `attention` when Berlioz has no supported mapping, the filter is not declared or a root is uncovered; otherwise `verify`: the dispatcher types (`REQUEST`, `FORWARD`, `ERROR`) and the order after the host's authentication cannot be read through the Servlet API |
| `fallback-login` | `password` (`none`, `incomplete`, `invalid`, `plain`, `hash`, as `GetAdminLogin`), `local-proxy` (`true` when `berlioz.admin.local-proxy` is active: set with a plain password) | `attention` for `incomplete` and `invalid` in every environment. `plain` or an active local proxy: `attention` in production, `observed` in dev., `verify` when unset. Otherwise `observed` |
| `configuration-load` | `status` (`GlobalSettings.getLoadDiagnostics().status()`, as the Overview) | `attention` for `reload-failed` and `startup-failed`, linking to Config, which shows the cause and whether Berlioz kept the last valid settings or fell back to defaults; otherwise `observed` |
| `control-network` | `value` of `berlioz.control.network` (`off`, `loopback`, `lan`; an unrecognized value is reported as `off`, as Berlioz treats it) | `off`: `observed`. `loopback`: `attention` in production, `observed` in dev., `verify` when unset (behind a proxy on the same machine, every request is from loopback). `lan`: `observed` in dev., otherwise `attention` |
| `control-key` | `configured` (`true` or `false`) | `observed`. Never the key, its length or a strength score |
| `error-detail` | `value` of `berlioz.errors.detail` (`minimal`, `standard`, `full`; an unrecognized value is reported as `minimal`, as Berlioz treats it) | `full`: `attention` in production, `observed` in dev., `verify` when unset. Otherwise `observed` |
| `profiling` | `enabled` (`berlioz.profile`) | `true`: `attention` in production, `observed` in dev., `verify` when unset. `false`: `observed` |
| `session-tracking` | `modes` (`ServletContext.getEffectiveSessionTrackingModes()`: `COOKIE`, `URL`, `SSL`) | `URL` included: `observed` in dev., otherwise `attention` (session IDs in URLs leak through logs, history and the `Referer` header). Otherwise `observed` |
| `session-cookie` | `secure`, `http-only` (`SessionCookieConfig.isSecure()`, `isHttpOnly()`); `name` only when it uses the `__Host-` or `__Secure-` prefix | `observed` when both are `true`. Otherwise `verify`: `false` is also the value when nothing is configured, and containers can set these attributes themselves, so the page says to check the `Set-Cookie` header |
| `session-timeout` | `minutes` (`ServletContext.getSessionTimeout()`, Servlet 4.0; zero or less: sessions do not expire) | `observed`. No recommended value is imposed |
| `transport` | `request-secure` (whether this admin request has the `https` scheme as the container sees it, after any forwarded headers it applies) | Always `verify`: HTTPS for every user, HSTS, the proxy's restrictions on `/bzadmin` and on Berlioz control URLs, and whether the container is reachable without the proxy cannot be established from settings |

A check whose source is unavailable is left out, and the page shows "Not available" in its row, rather than guessing: for example the servlet context outside a request that the filter processed, or a container that does not implement a Servlet 4.0 method. Absent is not `observed`.

## Output

The generator `org.pageseeder.bzadmin.application.GetSecurityReview` runs in the `bzadmin-application` service, like the other generators of that page, and the stylesheet shows its output in the Security view only. It requires `VIEW` and writes XML or JSON:

```xml
<security-review environment="production" environment-source="configured">
  <check id="environment" result="observed" value="production" source="configured"/>
  <check id="control-network" result="attention" value="lan"/>
  <check id="session-cookie" result="verify" secure="false" http-only="true"/>
  <check id="transport" result="verify" request-secure="true"/>
</security-review>
```

`@id` and `@result` are stable; the facts of each check are the attributes in the table above, typed in JSON (booleans, numbers, and arrays for `modes` and `uncovered`, which are space-separated in XML). The order of the checks is the order of the table. Implementation: `GetSecurityReview` gathers the facts; `SecurityChecks` holds the rules, without reading any setting.

## Presentation

Under its heading, the view shows four key metrics: the number of checks that need attention (a warning when there are any, with their names), the number to verify on the host, the environment hint and the fallback login. The environment hint and the fallback login are marked as a warning when their check needs attention. The counts are of what to act on only: there is no count of observed checks, no total and no tick, so that no attention does not read as secure. A panel follows with the introduction, the environment hint and what each result means.

Each check is then a row of a sortable table, with its result as a tag and a sentence from the stylesheet. The table sorts by check and by result; sorted by result, attention comes first, then verify, observed and not available. Attention uses the warning tag, Observed the plain tag, and Verify an outlined tag, so no result reads as a pass. Where an existing view shows or explains the check, the sentence links to it: Application Overview, Config, or its Login view. The name of every check has an info button whose popover explains the check and what to do, the same guidance as the [security checks guide](../guides/security.md): the page is self-contained and has no external link. It has no colour or wording that suggests a score.

## Constraints

- **Read-only:** opening the view reads settings and servlet context values only. It changes no state, sends no request, opens no file and does not create a session.
- **No secrets:** never the password, hash, control key, user names or the values of unrecognized settings. Facts are fixed vocabularies, booleans and numbers, except the session cookie name, which is shown only when it has a standard prefix.
- **No inference beyond the settings:** the view does not claim what cookies browsers receive, which control URLs are reachable from outside, or what the transport guarantees. It says what the host must check instead.
- **Reuse:** the fallback-login status comes from `GetAdminLogin.status`, the mapping checks from `InstallationCheck` and `BerliozMappings`, the load status from Berlioz's load diagnostics, and the ceiling from `AccessCeiling`. No check duplicates a rule kept elsewhere.

## Tests

- **Unit tests** (`SecurityChecksTest`): the result of each check for every environment (unset, `development`, `production`, invalid), from the facts.
- **Packaged-host tests** (`SecurityReviewTest`): the view for each `HostExample`. They check its facts against the test hosts' descriptors and configuration (`web-container.xml` configures sessions; the others keep the container's defaults), the environment hint switched by a configuration reload, the absence of the fixture secrets in every format and of `Set-Cookie`, and that only the Security view shows the checks.
