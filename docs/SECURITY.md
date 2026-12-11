---
title: Security
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Security

## Data handling and trust boundaries

Keep Discord webhook URLs and cloud credentials outside source, build metadata and logs. Prefer scoped environment or protected local config. Redact webhook URLs, auth headers, tokens and player-identifying strings before storage, alerts and export. Restrict config and databases to the server account. Validate queue sizes, intervals, URLs, export limits and HTTP timeouts. Restrict destinations and redirects and send no automatic Discord mentions.

Use separate command permissions for status, diagnosis and administrative actions. Authenticate server ingest independently from operator accounts. Enforce tenant access in every API layer and include negative tests for cross-tenant object IDs. Use encrypted transport, rotation, short-lived tokens where feasible, and audit sensitive actions. Minimize retained player data and support configured retention and export.

Pin and verify dependencies and wrappers. Keep release credentials out of untrusted CI contexts. Publish checksums with release artifacts and require explicit opt-in to an update channel. Run the watchdog under a scoped service account, keeping recovery actions explicitly configured and bounded.
