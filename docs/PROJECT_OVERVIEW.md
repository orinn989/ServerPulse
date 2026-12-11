---
title: Project Overview
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Project Overview

## Product and audience

ServerPulse helps Minecraft operators determine what degraded, when it started, what evidence is available, and when the server recovered. It is designed for Vietnamese and international server owners, network administrators, hosting providers, and plugin developers.

| Module | Operator question |
| --- | --- |
| Performance and JVM | Did tick time, CPU, heap, or GC change? |
| World and region metrics | Do loaded chunks or entities correlate with load? |
| Network | Are latency spikes widespread or isolated to individual connections? |
| Plugin faults | Which plugin owns the failing code, and does the failure align with the incident? |
| Incidents and alerts | When did degradation start, recover, and recur? |
| Watchdog | Did the process exit, restart or fail readiness? |
| History and dashboard | How does this server compare with its own baseline or with other servers? |

Java 21 and Gradle Kotlin DSL are the starting targets. Paper and Folia are first-class compatibility targets. Local history uses SQLite. Discord webhooks provide outbound alerts. Spark and JFR offer optional deeper diagnostics. An external watchdog and an optional PostgreSQL-backed service extend the standalone plugin.

Operating principles include scheduler ownership, bounded memory, asynchronous I/O, evidence-based attribution, configurable retention, and graceful degradation when a collector or integration fails. Packet loss requires a suitable measurement source. Process death requires an observer outside the JVM. Editions and commercial scope are proposed in [Product Vision](PRODUCT_VISION.md).
