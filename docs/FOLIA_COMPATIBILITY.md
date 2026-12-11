---
title: Folia Compatibility
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Folia Compatibility

## Scheduler ownership

| API surface | Execution context |
| --- | --- |
| Global state explicitly owned by the platform | Global scheduler |
| Region-owned world and location data | Region scheduler for the owner location |
| Entity and player data | Entity scheduler with movement and retirement handling |
| Aggregation, storage and HTTP | Async scheduler or bounded dedicated executor |
| Paper server-owned code | Paper adapter's server scheduler |

Capture immutable snapshots on the owning context and pass those snapshots to async processing. Avoid a universal main-thread assumption. Sampling across regions is time-windowed. Skip retired entities and unloaded regions and report partial samples. Capability-gate world-wide scans and any unsupported API.

- [ ] Test startup, shutdown, reload policy and command permissions on Paper and Folia.
- [ ] Test moving and retiring entities, chunk unloads and independent active regions.
- [ ] Stress concurrent sampling and verify queue limits, collector gaps and zero ownership exceptions.
- [ ] Validate scheduler cancellation and shutdown under SQLite and HTTP faults.
- [ ] Add the Folia support declaration after the compatibility gate passes. Use a test artifact with metadata scoped to the Folia validation environment beforehand.
