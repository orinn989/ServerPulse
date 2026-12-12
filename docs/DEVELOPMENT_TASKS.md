---
title: Development Tasks
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-12
---

# Development Tasks

## Priority and status

P0 covers correctness, safety and MVP delivery. P1 covers first commercial release requirements. P2 covers expansion, and P3 covers research or later integrations. Every entry includes executable acceptance and test criteria. Open product decisions remain in [Master Roadmap](MASTER_ROADMAP.md).

## Stage 1 — Repository audit and architecture

- [x] SP-DOCS-001 — Establish the source inventory and architecture baseline
  - Priority: P0
  - Status: DONE
  - Module: Documentation
  - Description: Establish the source inventory and architecture baseline.
  - Technical implementation: Record repository state, diagram dependencies, and publish open decisions.
  - Dependencies: None.
  - Acceptance criteria: All required documents link correctly and describe the observed repository.
  - Testing requirements: Verify task IDs, dependency order and links.
  - Estimated complexity: S
  - Notes: Empty repository baseline.

Expected output: Establish the source inventory and architecture baseline.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 2 — Core foundation

- [ ] SP-CORE-001 — Create a reproducible Java 21 plugin build
  - Priority: P0
  - Status: REVIEW
  - Module: Core
  - Description: Create a reproducible Java 21 plugin build.
  - Technical implementation: Initialize Kotlin DSL and Gradle wrapper, pin an approved Paper API, add plugin metadata and a start/stop entry point.
  - Dependencies: SP-DOCS-001.
  - Acceptance criteria: Clean checkout builds a JAR that loads and stops on the selected Paper version.
  - Testing requirements: CI build plus Paper smoke test.
  - Estimated complexity: M
  - Notes: The Java 21 build passed in [GitHub Actions](CURRENT_STATUS.md#github-actions-verification). Keep in REVIEW until the selected Paper build passes the full [smoke test](TESTING_STRATEGY.md#reproduce-the-gates), including readiness and clean shutdown.

- [ ] SP-FOLIA-001 — Add scheduler ownership contracts
  - Priority: P0
  - Status: REVIEW
  - Module: Platform
  - Description: Add scheduler ownership contracts.
  - Technical implementation: Expose global, region, entity and async scheduling with cancellation handles and retirement handling. Implement Paper and Folia adapters behind capability probes.
  - Dependencies: SP-CORE-001.
  - Acceptance criteria: Collectors can request owner-specific execution and shutdown cancels registered work.
  - Testing requirements: Unit-test adapter contracts and run multi-region scheduler fixtures before public support claims.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-CORE-002 — Implement bounded ingestion and configuration
  - Priority: P0
  - Status: REVIEW
  - Module: Core
  - Description: Implement bounded ingestion and configuration.
  - Technical implementation: Validate capacities, intervals and shutdown deadlines. Use fixed-size ingress, immutable observations and counters for overflow and unavailable collectors.
  - Dependencies: SP-CORE-001.
  - Acceptance criteria: Memory stays bounded when the consumer stalls and loss is visible.
  - Testing requirements: Inject invalid config, producer bursts and shutdown races.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-SECURITY-001 — Add permissions and evidence redaction
  - Priority: P0
  - Status: REVIEW
  - Module: Security
  - Description: Add permissions and evidence redaction.
  - Technical implementation: Gate commands by role and sanitize credentials, webhook URLs and sensitive attributes before data reaches durable sinks.
  - Dependencies: SP-CORE-002.
  - Acceptance criteria: Redaction and permission checks apply to all enabled output paths.
  - Testing requirements: Use synthetic secret canaries and denied-player fixtures.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-TEST-001 — Define supported builds and overhead budgets
  - Priority: P0
  - Status: IN_PROGRESS
  - Module: QA
  - Description: Define supported builds and overhead budgets.
  - Technical implementation: Record exact JDK and server builds, hardware, workload, tick p95/p99, allocation, CPU and heap budgets against a disabled-plugin baseline.
  - Dependencies: SP-CORE-001.
  - Acceptance criteria: The repeatable baseline supports pass or fail decisions for each collector.
  - Testing requirements: Repeat runs with fixed load and compare variance.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-BUILD-001 — Generate build provenance and operator commands
  - Priority: P1
  - Status: REVIEW
  - Module: Build
  - Description: Generate build provenance and operator commands.
  - Technical implementation: Generate resource metadata with Gradle inputs, read it via version and info commands, and expose unknown values explicitly.
  - Dependencies: SP-CORE-001, SP-SECURITY-001.
  - Acceptance criteria: CI artifact displays its actual source revision and UTC timestamp.
  - Testing requirements: Validate local and CI fixtures and invalid permissions.
  - Estimated complexity: S
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Create a reproducible Java 21 plugin build; Add scheduler ownership contracts; Implement bounded ingestion and configuration; Add permissions and evidence redaction; Define supported builds and overhead budgets; Generate build provenance and operator commands.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 3 — Performance monitoring

- [ ] SP-METRICS-001 — Collect bounded tick and uptime samples
  - Priority: P0
  - Status: REVIEW
  - Module: Metrics
  - Description: Collect bounded tick and uptime samples.
  - Technical implementation: Read supported TPS windows and MSPT, record tick spike thresholds, online count and uptime. Include units, timestamp and capability flags.
  - Dependencies: SP-FOLIA-001, SP-CORE-002, SP-TEST-001.
  - Acceptance criteria: Synthetic tick spikes appear in metrics and unsupported series read unavailable.
  - Testing requirements: Run Paper and Folia fixtures and compare overhead with baseline.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-METRICS-002 — Sample loaded chunks and entities safely
  - Priority: P1
  - Status: IN_PROGRESS
  - Module: World metrics
  - Description: Sample loaded chunks and entities safely.
  - Technical implementation: Collect per-world and supported per-region counts with a sampling budget, partial-result marks and deferred aggregation.
  - Dependencies: SP-METRICS-001.
  - Acceptance criteria: World or region collection preserves thread ownership and never forces chunk loads.
  - Testing requirements: Exercise moving players, dense worlds and chunk unload.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Collect bounded tick and uptime samples; Sample loaded chunks and entities safely.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 4 — JVM and memory monitoring

- [ ] SP-METRICS-003 — Sample JVM and host resource counters
  - Priority: P0
  - Status: IN_PROGRESS
  - Module: JVM metrics
  - Description: Sample JVM and host resource counters.
  - Technical implementation: Read CPU, heap/nonheap, GC count and time, available pause events, disk and host I/O off tick threads. Label counter resets and unsupported providers.
  - Dependencies: SP-CORE-002, SP-TEST-001.
  - Acceptance criteria: Observations carry units, capture time and source capability.
  - Testing requirements: Exercise runtime GC, reset fixtures and inaccessible host metrics.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Sample JVM and host resource counters.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 5 — Plugin exception tracking

- [ ] SP-PLUGIN-001 — Capture bounded exception events
  - Priority: P0
  - Status: IN_PROGRESS
  - Module: Plugin faults
  - Description: Capture bounded exception events.
  - Technical implementation: Hook supported logs and fingerprint normalized exceptions. Cap frames, cause depth and cardinality and avoid recursive logging.
  - Dependencies: SP-CORE-002, SP-SECURITY-001.
  - Acceptance criteria: Burst repeats are counted with a usable redacted example.
  - Testing requirements: Inject exception storms, malformed traces and repeated lifecycle hooks.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-PLUGIN-002 — Resolve ownership with provenance
  - Priority: P1
  - Status: IN_PROGRESS
  - Module: Plugin faults
  - Description: Resolve ownership with provenance.
  - Technical implementation: Prefer loaded-code ownership and code source, compare package mappings and record shared-library ambiguity.
  - Dependencies: SP-PLUGIN-001.
  - Acceptance criteria: Fixtures identify owned frames and preserve uncertainty for shared frames.
  - Testing requirements: Test shared libraries, shaded packages and ambiguous class names.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Capture bounded exception events; Resolve ownership with provenance.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 6 — Scheduler and plugin performance

- [ ] SP-PLUGIN-003 — Measure supported task and event hooks
  - Priority: P1
  - Status: BLOCKED
  - Module: Plugin faults
  - Description: Measure supported task and event hooks.
  - Technical implementation: Capture sampled monotonic durations with ownership, duration budget and instrumentation coverage flags.
  - Dependencies: SP-PLUGIN-002, SP-FOLIA-001, SP-TEST-001.
  - Acceptance criteria: Slow supported handlers produce evidence within the measured overhead budget.
  - Testing requirements: Run controlled slow-task and event fixtures on supported versions.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Measure supported task and event hooks.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 7 — Network intelligence

- [ ] SP-NETWORK-001 — Collect latency and connection evidence
  - Priority: P1
  - Status: REVIEW
  - Module: Network
  - Description: Collect latency and connection evidence.
  - Technical implementation: Sample ping on owning schedulers, compute median and p95, classify disconnects and connection timeouts using supported source fields.
  - Dependencies: SP-FOLIA-001, SP-CORE-002, SP-SECURITY-001.
  - Acceptance criteria: Latency spikes and explicit timeout reasons are visible and unknown reasons remain unknown.
  - Testing requirements: Inject jitter, partial data and player retirement.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-NETWORK-002 — Evaluate packet signal sources
  - Priority: P3
  - Status: IN_PROGRESS
  - Module: Network
  - Description: Evaluate packet signal sources.
  - Technical implementation: Prototype supported proxy counters with the source and direction and validate any loss denominator under controlled packet loss.
  - Dependencies: SP-NETWORK-001.
  - Acceptance criteria: Unsupported loss remains unavailable and observer limits are documented.
  - Testing requirements: Compare controlled loss with known ground truth.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Collect latency and connection evidence; Evaluate packet signal sources.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 8 — Discord alert engine

- [ ] SP-DISCORD-001 — Deliver bounded asynchronous webhook notifications
  - Priority: P0
  - Status: IN_PROGRESS
  - Module: Alerts
  - Description: Deliver bounded asynchronous webhook notifications.
  - Technical implementation: Implement request timeouts, delivery queue, bounded retries, Retry-After, grouping and cooldown. Disable automatic mentions and redact destinations.
  - Dependencies: SP-CORE-002, SP-SECURITY-001.
  - Acceptance criteria: HTTP errors degrade delivery without blocking tick work or leaking secrets.
  - Testing requirements: Inject 429, 400, 500, timeout and queue saturation.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Deliver bounded asynchronous webhook notifications.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 9 — Incident management

- [ ] SP-INCIDENT-001 — Record incident onset, evidence and recovery
  - Priority: P0
  - Status: REVIEW
  - Module: Incidents
  - Description: Record incident onset, evidence and recovery.
  - Technical implementation: Implement opening and resolving from consecutive windows, category and severity rules, timeline evidence and bounded pre/post samples.
  - Dependencies: SP-METRICS-001, SP-METRICS-003, SP-STORAGE-001, SP-DISCORD-001.
  - Acceptance criteria: One stable incident ID retains evidence and triggers eligible onset and recovery alerts.
  - Testing requirements: Replay spikes, oscillations and restart during an open incident.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Record incident onset, evidence and recovery.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 10 — Crash and recovery watchdog

- [ ] SP-CRASH-001 — Observe external process exit and readiness
  - Priority: P1
  - Status: REVIEW
  - Module: Watchdog
  - Description: Observe external process exit and readiness.
  - Technical implementation: Track process generation, exit state, log evidence and readiness. Persist state and classify graceful shutdown, OOM/watchdog evidence and loops.
  - Dependencies: SP-INCIDENT-001, SP-SECURITY-001.
  - Acceptance criteria: Restart tests produce one outage and an accurate persisted recovery window.
  - Testing requirements: Simulate PID reuse, abrupt death, readiness failure and agent restart.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-CRASH-002 — Integrate opt-in restart policy
  - Priority: P2
  - Status: IN_PROGRESS
  - Module: Watchdog
  - Description: Integrate opt-in restart policy.
  - Technical implementation: Delegate to a scoped service manager and enforce restart backoff, limits and maintenance suppression.
  - Dependencies: SP-CRASH-001.
  - Acceptance criteria: Disabled configuration never requests a restart and enabled policy stops at its limit.
  - Testing requirements: Run mocked service and isolated Linux/Docker scenarios.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Observe external process exit and readiness; Integrate opt-in restart policy.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 11 — Diagnostic and root cause engine

- [ ] SP-DIAG-001 — Correlate incidents with historical evidence
  - Priority: P1
  - Status: REVIEW
  - Module: Diagnostics
  - Description: Correlate incidents with historical evidence.
  - Technical implementation: Compare baseline windows across tick, JVM and fault metrics, incorporate supported network and scheduler evidence, and label confidence with provenance.
  - Dependencies: SP-INCIDENT-001, SP-PLUGIN-002, SP-STORAGE-001.
  - Acceptance criteria: Reports cite timestamps, sources and confidence without asserting unproven attribution.
  - Testing requirements: Replay mixed signals and unrelated concurrent failures.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-DIAG-002 — Integrate opt-in Spark and JFR evidence
  - Priority: P2
  - Status: REVIEW
  - Module: Diagnostics
  - Description: Integrate opt-in Spark and JFR evidence.
  - Technical implementation: Import supported profile summaries and approved JFR events with sampling windows, capture limits and profiling metadata.
  - Dependencies: SP-DIAG-001, SP-PLUGIN-003, SP-TEST-001.
  - Acceptance criteria: Profiles are linked to incident windows and disabled features add no collector load.
  - Testing requirements: Measure overhead, allocation patterns and unsupported runtime behavior.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-DIAG-003 — Evaluate JVM instrumentation and leak signals
  - Priority: P3
  - Status: IN_PROGRESS
  - Module: Diagnostics
  - Description: Evaluate JVM instrumentation and leak signals.
  - Technical implementation: Compare Byte Buddy, ASM and runtime instrumentation against Spark/JFR. Design a scoped, optional hook only after compatibility and overhead review.
  - Dependencies: SP-DIAG-002, SP-FOLIA-002.
  - Acceptance criteria: Document keep or reject decisions with overhead and attribution evidence.
  - Testing requirements: Measure retained resources and validate false-positive controls.
  - Estimated complexity: XL
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Correlate incidents with historical evidence; Integrate opt-in Spark and JFR evidence; Evaluate JVM instrumentation and leak signals.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 12 — Folia compatibility validation

- [ ] SP-FOLIA-002 — Pass Paper and Folia compatibility gates
  - Priority: P0
  - Status: BLOCKED
  - Module: Platform
  - Description: Pass Paper and Folia compatibility gates.
  - Technical implementation: Validate scheduler ownership, asynchronous boundaries, collector quality and shutdown on the published test matrix before declaring Folia support.
  - Dependencies: SP-FOLIA-001, SP-INCIDENT-001, SP-TEST-002.
  - Acceptance criteria: All required scenarios pass with no ownership errors.
  - Testing requirements: Stress region movement, world unload and failing sinks.
  - Estimated complexity: L
  - Notes: Run the separate Folia QA artifact on a recorded Folia build and capture region movement, entity retirement, world unload and shutdown results. The [preview CI run](CURRENT_STATUS.md#github-actions-verification) covers the Gradle build and automated tests.

Expected output: Pass Paper and Folia compatibility gates.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 13 — Storage and historical analytics

- [ ] SP-STORAGE-001 — Implement local SQLite history
  - Priority: P0
  - Status: REVIEW
  - Module: Storage
  - Description: Implement local SQLite history.
  - Technical implementation: Add numbered migrations, single writer, bounded transactions, idempotent event IDs, paginated reads and explicit degraded state.
  - Dependencies: SP-CORE-002, SP-SECURITY-001.
  - Acceptance criteria: Incident and metric data survive restart and transient write retries.
  - Testing requirements: Test migration, locked database, full disk and duplicate replay.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-STORAGE-002 — Implement retention, export and restore
  - Priority: P1
  - Status: REVIEW
  - Module: Storage
  - Description: Implement retention, export and restore.
  - Technical implementation: Prune rows in short batches, export redacted paginated records, and document and test a consistent backup/restore workflow.
  - Dependencies: SP-STORAGE-001.
  - Acceptance criteria: Retention preserves active incident evidence and backup restore reproduces records.
  - Testing requirements: Measure lock duration and validate old-to-new restore.
  - Estimated complexity: M
  - Notes: Record validation evidence against the declared platform matrix.

- [ ] SP-TEST-002 — Run failure and overhead regression gates
  - Priority: P0
  - Status: IN_PROGRESS
  - Module: QA
  - Description: Run failure and overhead regression gates.
  - Technical implementation: Exercise storage and delivery faults, high metrics cardinality, exception bursts, leak soak and shutdown; track collection loss and tick overhead.
  - Dependencies: SP-STORAGE-001, SP-DISCORD-001, SP-PLUGIN-001, SP-INCIDENT-001, SP-TEST-001.
  - Acceptance criteria: All Foundation budgets and resource cleanup gates pass for the MVP data path.
  - Testing requirements: Test on the declared platform matrix and archive repeatable measurements.
  - Estimated complexity: L
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Implement local SQLite history; Implement retention, export and restore; Run failure and overhead regression gates.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 14 — Cloud API and dashboard

- [ ] SP-CLOUD-001 — Add isolated multi-server ingestion and query API
  - Priority: P2
  - Status: REVIEW
  - Module: Cloud
  - Description: Add isolated multi-server ingestion and query API.
  - Technical implementation: Use scoped server tokens, tenant-scoped PostgreSQL records, idempotent batch ingest and paginated REST reads.
  - Dependencies: SP-STORAGE-002, SP-SECURITY-001.
  - Acceptance criteria: Tenant boundaries hold and replay preserves event counts.
  - Testing requirements: Test tenant crossover, token rotation and partial batch retries.
  - Estimated complexity: XL
  - Notes: The [preview CI workflow](CURRENT_STATUS.md#github-actions-verification) enables the PostgreSQL fixture for tenant isolation, idempotent replay and rejection of rotated keys. Add an end-to-end test that drops the acknowledgment after PostgreSQL commits and checks that replay leaves event counts unchanged.

- [ ] SP-DASHBOARD-001 — Expose multi-server metrics and incident history
  - Priority: P2
  - Status: REVIEW
  - Module: Dashboard
  - Description: Expose multi-server metrics and incident history.
  - Technical implementation: Build server overview, comparable time-series, incident timelines and configurable rules over the authorized API.
  - Dependencies: SP-CLOUD-001, SP-DIAG-001.
  - Acceptance criteria: Operators can filter by permitted server and inspect historical evidence.
  - Testing requirements: Verify access matrix and chart behavior with metric gaps.
  - Estimated complexity: XL
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Add isolated multi-server ingestion and query API; Expose multi-server metrics and incident history.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.

## Stage 15 — Enterprise and commercial expansion

- [ ] SP-ENTERPRISE-001 — Pilot hosting-provider onboarding
  - Priority: P3
  - Status: REVIEW
  - Module: Enterprise
  - Description: Pilot hosting-provider onboarding.
  - Technical implementation: Define fleet bootstrap, role delegation, audit events, integration boundaries and support procedures.
  - Dependencies: SP-DASHBOARD-001, SP-CRASH-002.
  - Acceptance criteria: A scoped pilot enrolls, monitors and offboards multiple servers with auditable access.
  - Testing requirements: Test tenant isolation, rollout rollback and revocation.
  - Estimated complexity: XL
  - Notes: Record validation evidence against the declared platform matrix.

Expected output: Pilot hosting-provider onboarding.
Definition of done: Pass the acceptance and testing requirements for each listed task and record the result.
