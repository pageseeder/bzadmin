# Configuration reference

These are Berlioz global properties, usually set in `config-<mode>.xml`. The host controls mode selection and configuration loading.

| Property | Meaning | Default behavior |
| --- | --- | --- |
| `berlioz.admin.role.view` | Comma-separated container roles granting `VIEW` | No roles grant access |
| `berlioz.admin.role.operate` | Comma-separated container roles granting `OPERATE`, including `VIEW` | No roles grant access |
| `berlioz.admin.access` | Ceiling on the access the host grants: `operate`, `view` (no operation) or `off` (404); any other value is `off` | `operate` |
| `berlioz.admin.environment` | Hint for the [Security view](../guides/security.md): `development` or `production`; changes no permission or operation | No hint: no environment-specific attention |
| `berlioz.admin.app-package` | The host's main Java package root, such as `com.example.shop`, labelled `[app]` where Logs, Application and Services abbreviate class and logger names; see [generator names](../design/metadata-contract.md#generator-names) | No `[app]` label; any value that is not a package name is treated as not set |
| `berlioz.admin.username` | Fallback BASIC login user | No default account |
| `berlioz.admin.password` | Fallback password; use a generated PBKDF2 hash for deployed hosts | No default password |
| `berlioz.admin.logs` | Comma-separated log files/directories relative to the data folder; replaces discovery, so list the application's log directories with others, such as Jetty's request logs: `logs,jetty-logs` | Discover logback file appenders when available |
| `berlioz.admin.logs.analysis-limit` | The most that the analysis of a request log reads, in MiB, from 1 to 1024: the end of a text file, or the start of an archive; see [request logs](../guides/configuration.md#request-logs) | 128 |
| `berlioz.admin.logs.recent-capacity` | Number of recent log events held (logback), from 1 to 4096; applied when the configuration is loaded or reloaded, keeping the events captured | 256 |
| `bastille.psml.root` | PSML repository root configuration; legacy name retained | See [repository contract](../design/psml.md) for fallback resolution |

For authentication precedence, HTTPS requirements, hash generation, filter mapping and XML examples, see [access integration](../access.md). Cache registration is a Java API, not a configuration property: see [cache integration](../guides/caches.md).

[Feature contracts](../design/README.md) define output fields, provider capabilities and resource budgets. [Compatibility](../design/build-contract.md) defines runtime and distribution requirements.
