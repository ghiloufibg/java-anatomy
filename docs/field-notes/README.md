# Field notes (reading only)

These notes cover things that are real and worth knowing but **cannot be run portably**: they need
a specific kernel, CPU architecture or toolchain. Per [ADR 0001](../adr/0001-one-portable-tier.md)
and [ADR 0002](../adr/0002-field-notes-are-reading-only.md), this repo never ships code that needs
them. Nothing in these notes was executed by this repository's build, and each says so where it
matters.

| Note | Topic |
|---|---|
| [memory-model-by-architecture.md](memory-model-by-architecture.md) | what litmus outcomes different CPUs allow |
| [linux-kernel-features.md](linux-kernel-features.md) | cgroups v2, CFS throttling, huge pages, NUMA, `perf`, `strace` |
| [openjdk-contributing.md](openjdk-contributing.md) | Phase 7: building the JDK and sending a change |
