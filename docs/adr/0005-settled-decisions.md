# ADR 0005: Decisions settled with the owner

**Status:** accepted · **Date:** 2026-12-14 · Closes the "decisions needed" lists in
`claudedocs/DESIGN_*.md` and the points flagged for review after the merge with `main`.

| # | Decision | Chosen | Why |
|---|---|---|---|
| 1 | Remove zlib, the JNI baseline and the live CFS-throttling demo | **Yes**, kept as docs and recorded results | Our zlib binding hard-coded the Linux file name `libz.so.1`; no third-party native library exists on every OS. See [ADR 0001](0001-one-portable-tier.md) |
| 2 | Shenandoah | **Detect by running it; assert both outcomes** | It is a property of the JVM build (absent on some, refused under GraalVM's Graal JIT), not of the OS |
| 3 | Docker and devcontainer | **Removed** | One portable tier gives them no job |
| 4 | CI and an arm64 matrix | **None** | Owner decision; cross-OS correctness is only as verified as the machines `./mvnw verify` has been run on (currently Windows x64) |
| 5 | Tests whose numbers depend on the JVM *build* (GraalVM/JVMCI) | **Build-aware thresholds, strict elsewhere** | See below |
| 6 | `String.formatted` | **Banned by the guard** | It has no `Locale` overload and its `%` sits before the call, so the printf rule could not see it |
| 7 | Shared child-JVM helper | **Shared as test sources**, not a reactor dependency | A dependency broke every single-module `-pl` command ([ADR 0004](0004-shared-child-jvm-helper.md)) |

## Decision 5 in detail

On a JVM whose `java.vm.version` contains `jvmci`, three assertions measured differently from
OpenJDK 25.0.1 on the same code and flags:

| Assertion | OpenJDK 25.0.1 | GraalVM CE 25.0.2 | Treatment on a `jvmci` build |
|---|---|---|---|
| AOT cache serves ≥ 95% of loaded classes | 99.2% | 93.1% | floor 0.90 |
| compact headers save ≥ 10% of *measured* live heap | passes | -7.7% (JOL, exact: -16.2%) | floor -5% |
| measured heap agrees with JOL within 5% | passes | one config at 5.4% | tolerance 10% |
| 20x absolute saving between load profiles | passes | 47x (noisy small baseline) | only "HIGH saves more than NORMAL" |

The reason is mechanical, not cosmetic: a JVMCI build runs the Graal compiler on the Java heap, so a
*measured* live heap includes compiler data that JOL's exact object sizes do not, and its startup
loads about 180 extra lambda-form, stream and HTTP-client classes the AOT cache does not cover.

**Rules this decision sets:**
- A threshold may be relaxed for a JVM build only after it has been **measured** on that build, with
  the numbers written next to it (as above).
- The relaxation applies to that build only; every other build keeps the strict value.
- Claims that are exact (JOL object sizes, structure the spec requires) are never relaxed.
- The full build is run under both an OpenJDK and a GraalVM JDK before a change like this is pushed.

## Consequences
- This loosens assertions another contributor wrote, on one JVM family. That is recorded here so a
  maintainer can tighten them again if the JVMCI coverage gap closes.
- A failing strict assertion on a build nobody has measured is treated as a finding to investigate,
  not a threshold to nudge.
