---
title: Build Info
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Build Info

## Build metadata contract

| Field | Source |
| --- | --- |
| Product, author | ServerPulse, Simple |
| Project and plugin versions | Gradle project version and generated plugin metadata |
| Build number, CI/CD build identifier | CI provider run ID and attempt, optional for local builds |
| Build timestamp | UTC ISO 8601 from CI or explicit reproducible source timestamp |
| Build profile and environment | Explicit Gradle property, CI name or local marker |
| Git commit and branch | CI revision and ref, or Git discovery in an actual checkout |
| Java and Gradle versions | Resolved toolchain and running Gradle version |
| Minecraft API version | Declared dependency coordinate |
| Paper and Folia compatibility | Tested matrix with platform versions and evidence |

Use Gradle input Providers for environment and project fields and generate a UTF-8 resource through a typed task. Wire it as an input to processResources. Represent unavailable fields explicitly and avoid collecting usernames, machine paths or secrets. Preserve reproducibility through an explicit source timestamp when required. Expose a permissioned read-only summary through /serverpulse version and /serverpulse info. Validate CI and local variants, missing Git metadata and UTC formatting.
