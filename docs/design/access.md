# Access and operation design

The host integration API and configuration examples are maintained in the [access guide](../access.md).

The host maps `AdminFilter` after authentication. It supplies an `AdminAccess` decision, uses container roles, or explicitly configures the fallback login. Permissions distinguish viewing diagnostics from performing operations. Inclusion of the JAR alone must expose no dynamic admin data.

The filter checks the route and dispatch, then places a request verdict. Overlay generators call `AdminGuard`; delegates in `org.pageseeder.bzadmin.guard` protect Berlioz generators. This second check protects services invoked outside the expected route or without the filter. The fallback password utility and login implementation stay in bzadmin as admin policy. Successful fallback credentials are cached only for the same configured username and password; changing either setting requires credentials to be verified again. Other credentials are checked within the limits of `LoginThrottle`: by client address (IPv6 by `/64` network, with a bounded number of clients tracked) and in the number of concurrent PBKDF2 computations. Throttled requests get 429 with `Retry-After`, without a check, and are audited at most once a minute so that they cannot fill the log.

The Config page makes password hashes for the fallback login on the server, with `AdminPassword`, rather than in the browser: one implementation of the hash format, tested once. The password is posted in the body to an operation of the internal API, like the BASIC credentials that the fallback login sends with every request, and is neither logged nor returned. A hash costs one PBKDF2 computation, so one is computed at a time, separately from the limits of `LoginThrottle` on logins. The page tells whether the configured password is a hash, never the password or the hash.

The hash is PBKDF2-HMAC-SHA256 (600,000 iterations, the OWASP recommendation) because every Java 11+ runtime has it: a hash made on one host is valid on any other. Argon2id is not used: no JDK provides it, so it would depend on a library on the host's classpath, and a hash made where that library is present would deny every login on a host without it. Its advantage, resistance to GPU attacks on a stolen hash, matters little for one fallback password kept in the host's configuration and checked within the limits of `LoginThrottle`. Its memory cost (tens of MiB a check) would also have to be bounded with the concurrent checks, and it is not FIPS-approved. The PHC format leaves room for another scheme (`$<scheme>$`): one added later would be accepted only where it can be verified, would report its own problem where it cannot, and would not replace PBKDF2 as the default for new hashes.

Operations use authorized POST requests. The filter checks CSRF headers/origin and restricts Berlioz control parameters to the appropriate control services. Raw output formats receive the same permission checks as HTML. Responses use no-store and an admin CSP; client code uses external scripts/styles and safe DOM construction. Follow the access guide for exact mappings, permission names and host examples.

## Access ceiling

The global property `berlioz.admin.access` caps the access that the host grants: `off`, `view` or `operate` (the default, the behavior of earlier versions). It is meant for mode-specific configuration (`config-<mode>.xml`), so one deployment can disable operations or the whole admin in a mode without changing `web.xml` or the host's authentication. It never grants a permission the host did not grant, and it does not change which source of access applies.

The value is trimmed and compared in lower case. Any other value, including an empty one, is `off`: a mistyped ceiling fails closed, like Berlioz's `berlioz.control.network`, and is reported once as a warning with the value. The filter reads the property on every request, so a configuration reload applies it to the next request.

- `off`: the filter answers 404 with `sendError`, so the container's or host's own 404 page applies. It does this first, before the login, the 401 challenge, login throttling, the home redirect or any control-parameter check, for every method and dispatch it processes. An operation refused this way is audited like other refused operations; reads are not.
- `view`: access is resolved as before, then `OPERATE` is removed from the verdict. Reads that `VIEW` permits proceed. Every operation (any method other than GET and HEAD, including control-parameter POSTs and the password hash) is refused with 403 and its own message, after the existing permission check and before the same-origin and control checks, and audited.
- `operate`: the host's `VIEW` and `OPERATE` decisions apply unchanged.

The verdict holds the capped access, so `AdminGuard.allows(req, OPERATE)` is false under `view`. The guard also reads the ceiling when a generator runs: this covers direct and alternate dispatches, a reload between the filter and the generator, and a request the filter processed before Berlioz was set up (the filter then cannot read the property and leaves the check to the guard). A generator denied by an `off` ceiling responds 404, otherwise 403.

Pages explain disabled operations. `GetBerliozControl` reports the ceiling when it removed `OPERATE` (`berlioz-control/@ceiling="view"`), so the control buttons and the password hash form give that reason instead of the missing permission. Other operation controls show the 403 message of the refused request. Application Overview reports the effective ceiling and its source in `access` (`@ceiling` `off|view|operate` and `@ceiling-source` `default|configured|invalid`, never the raw invalid value) and the permission of the current request (`@permission` `view|operate`).

Log capture and the audit logger continue under every ceiling. A host authentication filter or a container constraint that answers before `AdminFilter` can still answer first, with 401 or 403; a host that needs an unconditional external 404 must block the admin routes before that layer. The ceiling does not govern host services, Berlioz control parameters on public URLs (`berlioz.control.key`, `berlioz.control.network`) or Berlioz's generators that the host uses directly, without the delegates of `org.pageseeder.bzadmin.guard`; the overlay's generators and those delegates apply it wherever they are mapped.

`AccessCeilingTest` covers parsing and capping, and each host example under every ceiling, switched by a configuration reload.

Packaged-host tests cover filter, container BASIC and fallback integrations, anonymous and insufficient permissions, accidental inclusion, misconfiguration, dispatch paths and control attempts. See `AccessPolicyTest`, `OperationDispatchTest` and `DirectInvocationTest`.

Future framework integration is tracked in the [roadmap](../../ROADMAP.md). Retain verdict checks until a replacement framework API is released, adopted and tested.
