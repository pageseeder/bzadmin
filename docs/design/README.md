# Feature design documentation

These documents explain current behavior, integration contracts and design rationale. Start with [architecture and principles](../architecture.md). Source and tests define behavior; the [roadmap](../../ROADMAP.md) tracks future work.

| Feature | Design | Main evidence |
| --- | --- | --- |
| Packaging, provider ownership and compatibility | [Build contract](build-contract.md) | Dependency-boundary and staged-artifact tests |
| Access and operations | [Access design](access.md), [host integration guide](../access.md) | AccessPolicyTest, OperationDispatchTest, DirectInvocationTest, AccessCeilingTest |
| Configuration and services | [Metadata contract](metadata-contract.md) | BerliozMetadataTest, ConfigReloadTest, ServiceReloadTest |
| Cache administration | [Cache contract](cache-contract.md) | CacheAdminTest and isolated provider tests in `overlay/src/cacheTest` |
| PSML files | [Repository and browsing](psml.md) | PsmlFilesTest and repository unit tests |
| Redirects and forwards | [Redirects contract](redirects.md) | RedirectsTest, SnapshotFieldsTest and TargetsTest |
| Logs | [Files, request logs and recent events](logs.md) | AdminOperationsTest, LogTailTest, CompressedLogTailTest, LogFilesTest, RequestLineTest, RequestFilterTest, RequestScanTest, NoLogbackHostTest and isolated logback tests |
| Request trends (file summary and view of one file in beta since 0.14.3; page of several days drafted for 0.14.4) | [Request trends](log-trends.md) | ClientSketchTest, RequestTrendTest, LogsXsltTest, AdminOperationsTest and DirectInvocationTest |
| Logging configuration | [Logging configuration](logging-configuration.md) | LogbackInspectionTest, LoggingConfigurationOutputTest, LogsXsltTest, LoggingConfigurationTest and NoLogbackHostTest |
| XSLT | [Resources and documentation](xslt.md), [resolver decision](xslt-resolution-decision.md) | XsltDocumentationTest and resolver/documenter tests |
| Application and system | [Diagnostics](diagnostics.md), [output schemas](metadata-contract.md) | DiagnosticsTest and frontend sampling tests |
| Security view | [Security view](security.md), [guide](../guides/security.md) | SecurityChecksTest and SecurityReviewTest |

What Berlioz could fix or expose to replace overlay workarounds: [proposals for Berlioz](berlioz-proposals.md).
