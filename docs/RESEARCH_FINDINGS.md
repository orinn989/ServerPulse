---
title: Research Findings
project: ServerPulse
author: Simple
version: 1.0
status: Draft
last_updated: 2026-12-11
---

# Research Findings

## Transport and loss measurement

Paper exposes player latency estimates and certain disconnect reasons. They support latency distribution, coverage and timeout observations. TCP retransmissions, disconnects, client round-trip latency and application message loss have different meanings. A server-side ratio requires an independently controlled probe or transport counters with a denominator scoped to the same connection and interval.

Evaluate a future proxy integration using paired send/receive sequence counts, duplicate handling, neutral clock assumptions and distinct direction labels. Compare it in an isolated test against known 0%, 1% and 5% loss, burst loss, and added latency with zero loss. Publish sample counts, measurement uncertainty and the tested protocol before exposing a packet-loss metric. ServerPulse currently omits packet loss and per-packet inspection from its product metrics.

## JVM diagnostics

| Method | Decision |
| --- | --- |
| Spark | Use the platform profiler for sampled CPU evidence. Allow an operator to attach a report reference after reviewing its contents |
| JFR | Provide an optional bounded on-demand capture of numeric GC and allocation evidence |
| Byte Buddy or ASM | Defer method weaving until supported APIs, Spark and JFR demonstrably fail to answer an operator question and a measured overhead budget is available |
| Heap retention | Treat sustained growth after GC as a hypothesis and use profiles or retained-object analyses to investigate |

A fault burst can corroborate an incident. It does not establish causality or identify a memory leak. Compare independent observations and perform a controlled workload reproduction before changing production plugins.
