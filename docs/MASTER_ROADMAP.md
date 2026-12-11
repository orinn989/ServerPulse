---
title: Master Roadmap
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Master Roadmap

## Release phases

Each phase after Foundation depends on the preceding release gate. Future research can begin after its task-specific prerequisites. No dates are assigned. Within a phase, follow the dependency order in [Development Tasks](DEVELOPMENT_TASKS.md).

| Phase | Objective | Scope and implementation order | Acceptance criteria | Complexity | Risk | Deliverable |
| --- | --- | --- | --- | --- | --- | --- |
| Foundation | Establish the build, scheduler, safety and QA contracts | SP-DOCS-001, SP-CORE-001, SP-FOLIA-001, SP-CORE-002, SP-SECURITY-001, SP-TEST-001 | A clean checkout builds, loads and stops on the selected Paper version. Adapter contracts and the overhead baseline are recorded. | L | Unresolved runtime and API versions | Wrapper, adapter contracts, baseline report |
| MVP | Provide local monitoring, incident history and reliable alerts | SP-METRICS-001, SP-METRICS-003, SP-PLUGIN-001, SP-STORAGE-001, SP-DISCORD-001, SP-INCIDENT-001, SP-TEST-002, SP-FOLIA-002 | Tick and JVM spikes create and resolve incidents. Failed sinks keep queues bounded. Declare Folia support after the full matrix passes. | XL | Queue saturation, SQLite contention, thread ownership | Validated plugin JAR and release test report |
| V1.0 | Provide usable operator diagnostics and auditable builds | SP-BUILD-001, SP-PLUGIN-002, SP-PLUGIN-003, SP-NETWORK-001, SP-DIAG-001, SP-STORAGE-002 | Operators can identify the build, follow diagnostic evidence and restore history. | XL | Incorrect attribution and missing network fields | Diagnostic reports, operator commands and backup procedure |
| V1.1 | Extend world metrics and external recovery observations | SP-METRICS-002, SP-CRASH-001 | World metrics preserve ownership and an external observer reports one outage and one recovery per process generation. | L | Stale process signals and uneven region coverage | World collectors and watchdog |
| V1.5 | Add deep profiling and controlled recovery | SP-DIAG-002, SP-CRASH-002 | Spark/JFR evidence stays within measured budgets and restart policy requires explicit enablement. | L | Profiler overhead and repeated restart loops | Profiler adapters and restart policy |
| V2.0 | Add an optional cloud API and multi-server dashboard | SP-CLOUD-001, SP-DASHBOARD-001 | Authorization tests prove tenant isolation and dashboards reproduce stored incident windows. | XL | Tenant isolation and historical-query cost | PostgreSQL service, REST API and dashboard |
| Enterprise | Support scoped hosting-provider fleet onboarding | SP-ENTERPRISE-001 | An isolated pilot verifies enrollment, monitoring, revocation and audit. | XL | Deployment variance and support cost | Onboarding and operator runbooks |
| Future research | Validate advanced measurement options | SP-NETWORK-002, SP-DIAG-003 | Publish measured limits and decisions before enabling new data sources. | L–XL | Overhead and false-positive risk | Measurement and instrumentation findings |

## MVP dependency path

```mermaid
flowchart TD
  audit["Repository audit"] --> core["Build, adapters and bounded ingestion"]
  core --> collect["Tick, JVM and exception collection"]
  core --> sinks["SQLite and Discord"]
  collect --> incident["Incidents and recovery"]
  sinks --> incident
  incident --> gates["Failure, overhead and Folia validation"]
```

Stage headings in the backlog identify workstreams. Build prerequisites such as SQLite storage and scheduler contracts take precedence over stage numbering. Before implementation, confirm the first Paper/Folia versions, package namespace, license, sampling defaults and acceptance budgets.
