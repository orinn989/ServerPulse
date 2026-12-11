---
title: Crash and Recovery
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Crash and Recovery

## External observation

An optional lightweight Java companion can observe a Linux service or Docker-managed process, with platform-specific adapters added only after tests. An in-process heartbeat supplies last-known metrics. The external observer tracks process identity plus start time, exit code if available, readiness, and redacted log evidence. A single missed heartbeat signals uncertainty. Process state confirms exit when available.

| Detection | Evidence |
| --- | --- |
| Unexpected exit | Process stops without a known maintenance or operator shutdown marker |
| Watchdog, JVM fatal error, OOM | Corroborated exit and bounded log or crash artifacts |
| Startup failure and restart loop | Repeated unsuccessful readiness windows and increasing restart count |
| Recovery and downtime | Confirmed readiness after outage, calculated from persisted timestamps |

Persist state atomically and identify events by process generation. Resume after watchdog restart without duplicate incidents. Use systemd or Docker restart policy as the single authority where present. Optional automatic restart requires explicit enablement, limits, backoff and operator identity, with no arbitrary shell input. Deploy with least privilege on Linux. In Docker use a scoped health or supervisor integration and avoid granting access to the Docker socket by default. Simulate exits, OOM evidence, stale PID, rotation, repeated restart and agent failure.
