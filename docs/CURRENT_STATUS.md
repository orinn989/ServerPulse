---
title: Current Status
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-12
---

# Current Status

## 0.2.0 preview implementation

The repository contains Java 21 source, a Gradle Wrapper, Paper plugin metadata, and a default configuration.

| Area | Status | Evidence |
| --- | --- | --- |
| Tick and JVM metrics | Implemented in preview | Paper TPS windows, average MSPT, player count and tick spikes, process uptime/CPU, heap/non-heap, cumulative GC and usable disk |
| Network | Implemented in preview | Sampled ping p50/p95, coverage and age, denied logins, selected disconnect reasons and latency threshold incidents |
| World metrics | Partial coverage | Event-observed chunk, living entity, mob, item and villager counts per world. Dynamic Folia-region totals and startup world census remain open |
| Plugin faults and diagnosis | Partial coverage | Up to 120 attributable Paper exceptions per minute, hashed signatures, correlated incidents, prior baseline, Spark references and optional JFR summaries. Arbitrary plugin method timing and classloader attribution remain open |
| History | Implemented in preview | SQLite WAL, migrations, atomic backup and CSV export, retention, hysteresis and persisted open incident state |
| Discord | Implemented in preview | Optional best-effort onset and recovery alerts, bounded queue and Retry-After. Live webhook validation remains open |
| Watchdog | Implemented in preview | External heartbeat, process identity and recovery tracking, with a supervisor-managed restart runbook. Failure before first plugin readiness needs supervisor evidence |
| Cloud and dashboard | Implemented in preview | PostgreSQL ingest, tenant isolation, 90-day scoped credentials and audit, paginated dashboard data, comparison charts and durable local outbox |
| Paper 1.21.11 and 26.3 | Separate validation targets | Sources compiled against Paper 1.21.11 and the API extracted from Paper 26.3 build 263. Paper 26.3 recognized the plugin before stopping at the Minecraft EULA prompt |
| Folia | Needs validation | Scheduler-aware collection paths and a separate QA artifact. The standard plugin descriptor does not advertise Folia support |
| Packet-loss and deeper instrumentation | Research | Documented source and validation requirements in [Research Findings](RESEARCH_FINDINGS.md) |

Run [Testing Strategy](TESTING_STRATEGY.md) before declaring platform compatibility or measured overhead targets. See [Development Tasks](DEVELOPMENT_TASKS.md) for remaining gates.

## GitHub Actions verification

- On 2026-12-11 UTC, the [Build workflow](https://github.com/orinn989/ServerPulse/actions/runs/48803239197) passed `Build and test` for preview commit `9e56569` on `main`. The workflow runs the Java 21 Gradle build with a disposable PostgreSQL 17 service and enables the PostgreSQL integration test.
- Paper runtime acceptance still requires a complete startup, readiness heartbeat, command, export, backup and shutdown run on the selected Paper build. Folia multi-region scheduler validation and overhead measurements remain open. Follow the [runtime and performance procedures](TESTING_STRATEGY.md#reproduce-the-gates).

## Verification in the development environment

- Gradle build with Java 21. All 13 tests passed, including SQLite migration and snapshot restore, a simulated Discord rate limit, cloud outbox replay and the PostgreSQL integration.
- PostgreSQL 17.11, disposable loopback cluster. Verified tenant isolation with overlapping server IDs, idempotent replay, out-of-order incident events, credential rotation and revocation, and audit output.
- Packaged Cloud API and dashboard. Verified the dashboard and static assets respond, operator and machine scopes differ, the time-series cursor paginates, and rotated keys cannot ingest.
- Packaged watchdog. Tracked a synthetic JVM PID, observed forced exit and recovered to a replacement generation.
- JFR. Started and completed a 30-second capture using Java 21 and verified that an overlapping capture was refused.
- Normal and Folia QA artifacts. Checked that only the QA artifact advertises Folia.
