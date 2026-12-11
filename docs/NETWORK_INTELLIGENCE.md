---
title: Network Intelligence
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Network Intelligence

## Measurements and alerts

| Signal | Source | Interpretation |
| --- | --- | --- |
| Player ping | Platform-supported round trip measurement | Connection latency, with freshness and sample count |
| Aggregate ping | Bounded rolling statistics | Median and p95 for online cohort, with minimum sample count |
| Connection failure and timeout | Supported login, disconnect or proxy signals | Categorize by explicit reason and use unknown when missing |
| Packet and byte metrics | Optional supported proxy or transport telemetry | Source-specific counts with units and scope |
| Packet loss | Explicit protocol or transport measurement with denominator | Unavailable until a validated source exists |

Tag metrics with source, platform and quality. Sample player-owned data through the applicable scheduler. Use session-scoped identities by default and avoid storing IPs or packet payloads. Apply hysteresis, minimum duration and cooldown. Compare latency with MSPT and disconnects before escalating. Validate with synthetic latency changes and partial telemetry failure. Document delayed observations, unsupported event sources and baseline warmup.
