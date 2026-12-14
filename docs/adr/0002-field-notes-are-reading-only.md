# ADR 0002: Host-specific knowledge lives in field notes, not in code

**Status:** accepted · **Date:** 2026-12-13 · Follows [ADR 0001](0001-one-portable-tier.md)

## Context
Some of what a JVM engineer needs to know exists only on particular hosts: cgroup v2 files, CFS
throttling, huge pages, NUMA, `perf`, other CPU architectures' memory models, and building OpenJDK
itself. ADR 0001 forbids code that needs them.

## Decision
Capture that knowledge in `docs/field-notes/` as **reading-only** notes. Each note states plainly
that this repository did not execute it, separates "observed here" from "from the manuals", and links
to the portable part of the lesson that *is* runnable (e.g. `ContainerProfile`, `CpuStatParser`,
`AccessModes`).

## Consequences
- The knowledge is kept without making the build depend on it.
- Field notes can be wrong in ways tests cannot catch. The mitigation is honesty about provenance, and
  the docs link check keeps their links to code valid.
- A reader on the right hardware can verify a note and send a correction.
