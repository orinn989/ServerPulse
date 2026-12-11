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

## Reproduce the gates

- Run `./gradlew build` for the Java and SQLite suites. Set `SP_TEST_POSTGRES_URL`, `SP_TEST_POSTGRES_USER`, and `SP_TEST_POSTGRES_PASSWORD` to enable tests against a dedicated disposable PostgreSQL database. CI provisions its own PostgreSQL service.
- On Windows PowerShell, run `pwsh -File tools/Test-Paper.ps1 -PaperJar <runtime.jar> -PluginJar <plugin.jar> -Java <java.exe> -AcceptMinecraftEula` after accepting the Minecraft EULA. The harness starts a loopback-only Paper server in a fresh temporary directory, checks status, export and backup, and shuts it down.
- Build `./gradlew foliaTestJar` and exercise the QA artifact on a separate Folia server. Move players between independent regions, retire entities, unload worlds, and check scheduler ownership and startup/shutdown behavior. Release the normal Folia-enabled plugin only after the validation matrix passes.
- For the performance gate, use the same world, server build, JVM flags and player workload for three baseline and three enabled runs. Compare a fixed warmup and capture window, record tick p95/p99, CPU, allocation rate, heap and dropped observations. Proposed targets are ≤1 ms added p95 tick time, ≤2 ms added p99, and zero dropped observations during the nominal workload. Record the hardware and supported workload before applying these thresholds.
