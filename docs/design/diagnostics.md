# Application and system diagnostics

Configuration and Services use the current Berlioz generators through guarded delegates. The [metadata contract](metadata-contract.md) maintains field-level schemas, redaction rules, runtime-service authority and framework compatibility. It also specifies the application/system XML and CPU sampling units.

`GetApplicationSummary` reports the host application, runtime/provider identity and servlet container (the filter supplies servlet context information). It avoids guessing configuration provenance or service origins that Berlioz does not expose.

`GetSystemSummary` reads JVM management counters for memory, pools, collectors, CPU and thread counts without an eager thread stack table. Unsupported metrics are absent, not invented zero values. `OptionalMetrics` accesses optional MBean attributes without linkage to vendor-specific management classes. The overlay's `GetSystemProperties` (it replaced Berlioz's) sorts the properties and redacts sensitive values by name and by value, the same in every output format; paths and user names stay visible (see the [system properties](metadata-contract.md#system-properties) rules).

`GetStorageInfo` reports the space of the volumes the application writes to, by role (`application`, `appdata`, `logs`, `temp`), grouped by volume, so that a separate mount for the app data or the logs is reported on its own and a shared volume once. It reports `usable` space (what the JVM can write, without the space reserved for the system) as the headline, and omits values a file system does not report plausibly (no total, more than 1 EiB, space beyond the total) rather than showing zero or a percentage of an arbitrary total. Paths and device names are never reported; quotas are not visible to the JVM.

Threads load on demand through `ListThreads`; `GetThreadInfo` loads a selected thread's stack and lock information. Listings emit at most 2000 threads; single-thread stacks stop at 256 frames. Origin classification is heuristic and reports its basis. Listing currently gathers all live stacks before limiting output, so the output bound is not a bound on JVM stack-capture cost. Virtual threads are not listed.

Live CPU charts use cumulative counters from Berlioz's `GetCpuSample`, with deltas computed by `frontend/src/js/lib/cpu.js`; no sleeping request-thread sample is used. Per-thread CPU/allocation deltas use `threads.js`. The shared poller avoids overlap, pauses when hidden and limits the System live charts to five minutes. Missing counters, resets and first samples must not produce misleading rates.

Implementation: `overlay/src/main/java/org/pageseeder/bzadmin/application/`, `system/`, and the matching frontend page modules/XSLT. `DiagnosticsTest` and frontend CPU/thread/rate/poller tests cover these contracts. Future framework integration is tracked in the [roadmap](../../ROADMAP.md); `ThreadOrigin` remains overlay policy.
