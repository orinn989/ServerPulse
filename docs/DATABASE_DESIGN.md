---
title: Database Design
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Database Design

## Proposed schema

Use schema versioned migrations and stable event IDs. Store UTC epoch milliseconds as INTEGER in SQLite. Use PostgreSQL uuid, timestamptz, bigint and jsonb where applicable. Each PostgreSQL key and relationship is scoped by tenant_id. SQLite uses text IDs, integer times, real values, and text JSON with validation at ingestion.

| Table | Primary key | Fields and relationships | Index |
| --- | --- | --- | --- |
| servers | server_id | label, created_at | Cloud unique tenant and server |
| metric_samples | event_id | server_id FK, captured_at, metric_name, value, unit, dimension, quality | server, metric, captured_at |
| incidents | incident_id | server_id FK, category, severity, state, opened_at, resolved_at | server, state, opened_at |
| incident_evidence | evidence_id | incident_id FK, captured_at, source, redacted payload, confidence | incident, captured_at |
| fault_events | event_id | server_id FK, fingerprint, owner, count, first_seen, last_seen | server, fingerprint, last_seen |
| delivery_state | delivery_id | incident_id FK, sink identifier, attempts, next_attempt_at, status | status, next_attempt_at |

SQLite uses WAL where supported, foreign keys, a bounded writer with transactional batches, and bounded read queries. Retry only transient failures with a capped delay. A stable event ID and unique key make retry after an unknown commit outcome idempotent. Delete or roll up samples in short batches and preserve incident evidence according to its own retention. Select retention and compression after measuring data volume. Avoid raw IPs, packet contents and sensitive log values. Export redacted, paginated data and test backup restoration including WAL consistency. Before each schema change, test upgrade from a supported prior version and verify rollback or forward recovery. Cloud partitions and time indexes depend on measured load.
