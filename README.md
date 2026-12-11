# ServerPulse

ServerPulse 0.2.0 is a Minecraft monitoring preview with local SQLite history, tick and JVM metrics, ping and connection observations, event-based world metrics, plugin fault fingerprints, and threshold incidents. A separate watchdog monitors the JVM process, and an optional PostgreSQL service provides a multi-server dashboard.

## Build and run

Use JDK 21 and run `sh ./gradlew build` on Linux or `.\gradlew.bat build` in PowerShell. The build produces these artifacts in `build/libs/`.

| Artifact | Purpose |
| --- | --- |
| `ServerPulse-0.2.0.jar` | Paper plugin, with SQLite included |
| `ServerPulse-0.2.0-watchdog.jar` | Optional external watchdog |
| `ServerPulse-0.2.0-cloud.jar` | Optional PostgreSQL API and dashboard |

The plugin compiles against Paper 1.21.11. Build the separate Folia validation artifact with `sh ./gradlew foliaTestJar` for an isolated test. See [Current Status](docs/CURRENT_STATUS.md) for validation results.

For an isolated Paper server, place the plugin JAR in `plugins/`, start the server, and run `/serverpulse status`. Use `/serverpulse diagnose` for incident evidence, `/serverpulse worlds` for observed world totals, and `/serverpulse info` for build metadata.

ServerPulse writes configuration to `plugins/ServerPulse/config.yml` and history to `plugins/ServerPulse/history.sqlite`. History is retained for 14 days by default. The view and manage permissions default to operators. See [Operations](docs/OPERATIONS.md) for Discord, backup and restore, cloud enrollment, profiling and watchdog setup.

## Documentation

| Topic | Documentation |
| --- | --- |
| Project Overview | [PROJECT_OVERVIEW.md](docs/PROJECT_OVERVIEW.md) |
| Current Status | [CURRENT_STATUS.md](docs/CURRENT_STATUS.md) |
| Operations | [OPERATIONS.md](docs/OPERATIONS.md) |
| Architecture | [ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| Database Design | [DATABASE_DESIGN.md](docs/DATABASE_DESIGN.md) |
| Plugin Fault Intelligence | [PLUGIN_FAULT_INTELLIGENCE.md](docs/PLUGIN_FAULT_INTELLIGENCE.md) |
| Network Intelligence | [NETWORK_INTELLIGENCE.md](docs/NETWORK_INTELLIGENCE.md) |
| Crash and Recovery | [CRASH_RECOVERY.md](docs/CRASH_RECOVERY.md) |
| Folia Compatibility | [FOLIA_COMPATIBILITY.md](docs/FOLIA_COMPATIBILITY.md) |
| Testing Strategy | [TESTING_STRATEGY.md](docs/TESTING_STRATEGY.md) |
| Security | [SECURITY.md](docs/SECURITY.md) |
| Build Info | [BUILD_INFO.md](docs/BUILD_INFO.md) |
| Release Notes | [RELEASE_NOTES.md](docs/RELEASE_NOTES.md) |
| Contributing | [CONTRIBUTING.md](docs/CONTRIBUTING.md) |
| Technical Debt | [TECHNICAL_DEBT.md](docs/TECHNICAL_DEBT.md) |
| Product Vision | [PRODUCT_VISION.md](docs/PRODUCT_VISION.md) |
| Research Findings | [RESEARCH_FINDINGS.md](docs/RESEARCH_FINDINGS.md) |
| Master Roadmap | [MASTER_ROADMAP.md](docs/MASTER_ROADMAP.md) |
| Development Tasks | [DEVELOPMENT_TASKS.md](docs/DEVELOPMENT_TASKS.md) |

Project author: Simple.
