---
title: Testing Strategy
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Testing Strategy

## Verification matrix

| Layer | Scenarios | Gate |
| --- | --- | --- |
| Unit | Config boundaries, time-window aggregation, incident transitions, deduplication, redaction, attribution | Deterministic clocks and fixtures |
| Integration | SQLite migrations, partial write, lock contention, full disk, exporter and HTTP 429/5xx | Idempotent retry and bounded resource use |
| Paper and Folia | Startup, shutdown, scheduler ownership, chunk unload, actor movement and permissions | Declared platform/version matrix passes |
| Load and stress | Replay metric and exception bursts, stress multiple Folia regions, soak test | Compare tick p95/p99, CPU, heap and allocation against disabled-plugin baseline |
| Memory | Long soak, repeated startup/teardown, profiler enable/disable | No rising retained resources across steady-state windows |
| Watchdog | Forced exit, startup failure, OOM fixture, log rotation and recovery | One incident per generation, persisted state and correct downtime |
| Regression | Captured traces, disconnect fixtures and prior schemas | Reproducible symptoms and no regression across supported platforms |

Use isolated servers and synthetic webhook receivers. Record hardware, JDK, platform builds, workload and sample sizes. Set overhead budgets in Foundation through repeatable baselines and publish the measured results before compatibility or performance claims.
