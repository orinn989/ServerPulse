---
title: Release Notes
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Release Notes

## 0.2.0 preview

- Added world observation, ping distributions, disconnect counters and high-latency incidents.
- Added incident diagnosis, CSV export, SQLite backup, Spark report references and opt-in JFR summaries.
- Added separate JVM watchdog and PostgreSQL-backed dashboard artifacts, scoped server enrollment, durable cloud sync, and audit events.
- Added a Folia QA artifact and an isolated runtime smoke harness. See [Current Status](CURRENT_STATUS.md) for the latest runtime evidence.

## 0.1.0 preview

| Category | Entry |
| --- | --- |
| Added | Java 21 Gradle build, Paper tick and JVM sampling, plugin fault capture, SQLite history, incidents, status/build commands, and optional Discord delivery |
| Improvements | Bounded observation and alert queues, state persisted across restarts |
| Bug fixes | None recorded |
| Breaking changes | None recorded |
| Known issues | Runtime smoke tests, performance budgets, and live webhook validation are pending |
| Compatibility changes | Paper 1.21.11 is the initial compile target. Folia support has not been declared |

No released plugin versions were present at audit. For each release, record the verified runtime matrix, artifact checksum, user-facing changes, migration implications and unresolved issues.
