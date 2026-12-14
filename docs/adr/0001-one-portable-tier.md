# ADR 0001: One portable tier, no host-specific code

**Status:** accepted · **Date:** 2026-12-13

## Context
Running the original suite on Windows gave 9 failing tests, one module that did not build, and 4
tests silently skipped. Causes: a zlib binding hard-coded to `libz.so.1`, libc `open()`, a gcc/JNI
build, `/dev/shm`, cgroup v1 paths plus `bash`, and a Shenandoah test that assumed the flag exists.

## Options considered
1. **Tiers** (portable / adaptive / Linux-container-only) with capability probes and skips.
2. **One portable tier**: remove or replace anything host-specific.

## Decision
Option 2. Option 1 leaves green builds that prove nothing on most machines and needs Docker and CI
to be honest. The owner also required that the code run out of the box on every OS.

## Consequences
- Lost as runnable code: live CFS throttling, binding a third-party native library (zlib), a live
  JNI baseline. Kept as docs, recorded results and models.
- Gained: `build-guards` makes regressions a build failure; every test always asserts something.
- No Docker, devcontainer or CI. Cross-OS correctness is only as verified as the machines someone
  has actually run `./mvnw verify` on (currently Windows x64 only).
- Emulating containers with `-XX:ActiveProcessorCount`/`-XX:MaxRAM` is partial; the gap is modelled
  in `GcSelectionModel` and documented.
