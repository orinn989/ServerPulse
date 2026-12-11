---
title: Contributing
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Contributing

## Development workflow

Use Java 21, Gradle Kotlin DSL and the checked-in wrapper once available. Use lowercase reverse-domain packages under an owner-approved namespace, grouped by capability. Isolate platform API calls behind adapters and make evidence and storage models immutable. Keep queues and time windows bounded.

Branch from main for a scoped task and reference its task ID in the pull request. Use descriptive imperative commits. Include a summary, observable behavior, platform test evidence, data migration impact, and performance measurements where relevant. Document config and compatibility changes alongside code. Review scheduler ownership, cancellation and data handling before merge. Keep contributor artifacts, local configs, logs and credentials out of Git.
