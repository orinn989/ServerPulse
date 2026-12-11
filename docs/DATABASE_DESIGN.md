---
title: Database Design
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Database Design

## 0.2.0 local schema

SQLite schema version 4 retains `samples`, `faults` and `incidents` from version 1. It adds `network_samples` and `world_samples` (version 2), a durable `cloud_outbox` (version 3) and `spark_evidence` (version 4). Unsupported observations remain nullable, with `-1` used for unavailable tick spike counts. Opening and closing values remain on the incident independently of sample retention.

A worker writes transactions from a bounded queue. After restarting, an open incident retains its ID and begins a fresh recovery window. Retention removes old observations, closed incidents and expired Spark references in bounded batches. Backlogged JVM values reflect the time captured by the worker. Discord delivery begins after commit; optional cloud delivery uses a separate persistent outbox.

## 0.2.0 cloud schema

The PostgreSQL service creates `sp_servers`, `sp_keys`, `sp_samples`, `sp_incidents` and `sp_audit`. Server-related records use tenant and server ID as the data boundary. Retry-safe writes use an event ID within that boundary. The credential table stores token hashes and scope, with expiration and revocation timestamps. Cloud ingest begins after the local transaction commits. See [Operations](OPERATIONS.md) for retention and credential rotation.

## Proposed multi-server schema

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
