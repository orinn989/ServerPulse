---
title: Operations
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Operations

## Local plugin

| Action | Command or setting | Permission |
| --- | --- | --- |
| Inspect sampling and worker health | `/serverpulse status` | `serverpulse.view` |
| Inspect incident evidence and a historical baseline | `/serverpulse diagnose` | `serverpulse.view` |
| View bounded, observed per-world activity | `/serverpulse worlds` | `serverpulse.view` |
| Export up to 10,000 recent samples | `/serverpulse export`, writes `metrics.csv` | `serverpulse.manage` and `serverpulse.view` |
| Snapshot history while running | `/serverpulse backup`, writes `history-backup.sqlite` | `serverpulse.manage` and `serverpulse.view` |
| Run an on-demand 30-second JFR summary | `/serverpulse profile`, requires `diagnostics.jfr-enabled` | `serverpulse.manage` and `serverpulse.view` |
| Attach an existing Spark report | `/serverpulse spark <https://spark.lucko.me/...>` | `serverpulse.manage` and `serverpulse.view` |

Retain an external copy of any backup you want to keep before creating another. To restore, stop the Minecraft process, move the active `history.sqlite`, `history.sqlite-wal` and `history.sqlite-shm` if present into a quarantine directory, and copy the chosen snapshot to `history.sqlite`. Start the server and inspect `/serverpulse status`, then check the latest incident with `/serverpulse diagnose`.

For Discord, enable `discord.enabled`, set `SERVERPULSE_DISCORD_WEBHOOK` in the server process environment, and restart. Delivery is best effort with bounded retries. The status command shows failed and dropped deliveries. JFR captures run locally, summarize pause events and allocation samples, and remove the temporary recording. Spark references are supplied by the operator and ServerPulse does not fetch or upload reports.

## Watchdog

Run the standalone JAR under the same service account or a read-only account that can inspect the Minecraft PID and read its heartbeat. Use a writable, restricted state directory separate from the plugin data:

```sh
java -jar ServerPulse-0.2.0-watchdog.jar \
  /srv/minecraft/plugins/ServerPulse/heartbeat.properties \
  /var/lib/serverpulse-watchdog/state.properties 30
```

Set the stale threshold above the normal sampling interval at peak load. In Docker, use a shared read-only heartbeat directory and compatible PID namespaces, or run the observer on the host against an observer-visible PID. The watchdog classifies missing telemetry separately from a confirmed process exit. A compatible supervisor should collect stdout and retain its own restart and exit evidence.

Restart automation is defined in the service manager. A Linux systemd operator may explicitly enable `Restart=on-failure` with `RestartSec=15s`, `StartLimitIntervalSec=120s`, and `StartLimitBurst=3` for its Minecraft service. In Docker, choose one restart authority and disable it during maintenance. The watchdog never runs a shell or restarts Minecraft.

## Cloud and dashboard

Provision a dedicated PostgreSQL database and application user. Run the Cloud JAR with `SP_CLOUD_JDBC`, `SP_CLOUD_DB_USER`, and `SP_CLOUD_DB_PASSWORD` in its process environment. The service binds to loopback port 8080 by default. Set `SP_CLOUD_BIND` and `SP_CLOUD_PORT` explicitly for other deployments. For network access, put the app behind an HTTPS reverse proxy with request-size and timeout limits. Apply a PostgreSQL backup and retention policy appropriate to the deployment.

```sh
java -jar ServerPulse-0.2.0-cloud.jar issue-operator network-one admin
java -jar ServerPulse-0.2.0-cloud.jar serve
```

The issue command returns the operator token once. Store it in a secret manager. Use it as a bearer token for these operations, or enter it in the dashboard for monitoring. Use a separate `viewer` token for read-only dashboard access.

| API | Role | Behavior |
| --- | --- | --- |
| `GET /v1/servers` | Admin, viewer | List servers in the operator's tenant |
| `POST /v1/servers` | Admin | Enroll with JSON fields `id` and `label`, returns a server token once |
| `POST /v1/servers/{id}/rotate` | Admin | Revoke existing machine keys and return a replacement |
| `POST /v1/servers/{id}/revoke` | Admin | Revoke existing machine keys while retaining historical data |
| `GET /v1/audit` | Admin | Recent enrollment and key-management activity for the tenant |
| `GET /v1/servers/{id}/samples` | Admin, viewer | Up to 300 observations, with optional `before` and `beforeId` cursor |
| `GET /v1/servers/{id}/incidents` | Admin, viewer | Up to 100 recent incidents |
| `POST /v1/servers/{id}/ingest` | Assigned machine token | Deliver a batch of up to 100 samples and incident transitions |

Configure each Minecraft server with `cloud.enabled: true`, its `cloud.server-id`, and the separate `SERVERPULSE_CLOUD_URL` and `SERVERPULSE_CLOUD_TOKEN` environment variables. Cloud sends new observations from the durable local outbox. Retried batches are deduplicated by the backend. An outbox older than the most recent 10,000 retained records can lose entries under extended disruption. Status shows this session's drop count. Existing local history predating enrollment is not forwarded automatically.

## Scoped hosting pilot

Create separate test tenants with different operator keys, enroll the same server ID in both, and verify that each dashboard shows only its own data. Rotate one machine token and confirm the old token fails while the replacement resumes delivery. Revoke a test operator key with `java -jar ServerPulse-0.2.0-cloud.jar revoke-operator <tenant> <key-id>`. Check the tenant audit records before handing off. Credentials expire after 90 days. Schedule planned rotation and use deployment-specific retention, backups and service supervision.
