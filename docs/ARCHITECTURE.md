---
title: Architecture
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Architecture

## Plugin lifecycle and module dependencies

```mermaid
flowchart TD
  platform["Paper and Folia adapters"] --> snapshot["Immutable snapshots"]
  snapshot --> metrics["Metrics and fault ingestion"]
  metrics --> incidents["Incident and diagnostic engine"]
  metrics --> storage["SQLite history"]
  incidents --> storage
  incidents --> alerts["Discord delivery"]
  watchdog["External watchdog"] --> metrics
  storage --> export["Optional backfill and cloud export"]
```

| Boundary | Responsibility |
| --- | --- |
| Core domain | Immutable samples, evidence, incident transitions and sink interfaces, with no server API dependency |
| Platform adapter | Lifecycle, commands, scheduler primitives, per-metric capability flags |
| Ingestion | Bounded queues and fixed-window aggregates, with drop counters visible to operators |
| Storage | Single-writer SQLite batching, paginated reads, migrations and retention |
| Diagnostics | Consume versioned evidence, label attribution, evaluate recovery |
| Notifications | Queue and redact outbound deliveries, handle retry timing independently |
| Optional watchdog | Track actual process lifecycle and readiness without a dependency from plugin startup |
| Optional cloud | Validate versioned batches and isolate tenants, with PostgreSQL and dashboard behind an API |

Startup validates config, probes the platform, opens storage and starts scheduler-owned collection. Storage failure exposes a degraded state and invokes bounded buffering. Shutdown cancels producers, rejects new work, allows a bounded drain, and closes executors and sinks. Feature adapters should advertise unsupported metrics explicitly. A standalone plugin remains functional when the watchdog or cloud is absent. See [Folia Compatibility](FOLIA_COMPATIBILITY.md) for scheduler ownership and [Database Design](DATABASE_DESIGN.md) for consistency rules.
