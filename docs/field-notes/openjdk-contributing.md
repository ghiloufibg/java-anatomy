# Phase 7 — contributing to OpenJDK

**Status:** reading only, and deliberately so. Building the JDK needs a native C++ toolchain and
platform-specific prerequisites, which this repository refuses to require (see
[ADR 0001](../adr/0001-one-portable-tier.md)). This note is the map; the work happens in your own
checkout of OpenJDK, not in this repo's build. Nothing here was executed by this repository, and the
specifics below should be checked against the current
[OpenJDK Developers' Guide](https://openjdk.org/guide/) before you rely on them.

## The path, in order

1. **Read before touching.** Pick the area a previous phase used and read its source: the
   HotSpot files named in the [knowledge map](../knowledge-map.md) (`compilationPolicy.cpp`,
   `opto/escape.cpp`, `g1CollectedHeap.cpp`, `cgroupSubsystem_linux.cpp`) or the Java sources under
   `src/java.base` (`HashMap`, `AbstractQueuedSynchronizer`).
2. **Subscribe and lurk.** The mailing list for the area (`hotspot-dev`, `core-libs-dev`,
   `amber-dev`, `valhalla-dev`, `loom-dev`) is where design happens before code. Read a few weeks of
   threads about a feature you already know.
3. **Build the JDK** following the guide's build instructions for your OS (a `configure` step, then
   `make images`). Expect a long first build and platform prerequisites (a C++ compiler toolchain,
   autoconf, a boot JDK).
4. **Run the tests that cover your area** with `jtreg` (Java-level tests) and, for HotSpot, the
   gtests. A change without a test that fails before it and passes after is not ready.
5. **Start small.** Good first contributions are a failing test for a documented-but-unchecked
   behaviour, a javadoc correction, or a bug someone has already triaged. Find them in the JDK bug
   system (JBS) and comment before starting.
6. **Process.** Contributors sign the Oracle Contributor Agreement; changes go through a pull
   request against `openjdk/jdk` on GitHub, reviewed by a Reviewer of the relevant project, with the
   bot (Skara) driving integration.

## A reasonable first exercise

Reproduce, in your own JDK build, one finding from this repo — for example the `ThreadMXBean`
blind spot for class-initialization deadlocks (see
[class initialization](../concepts/class-initialization.md)) — and trace in the source *why* the
init lock is not a Java monitor. Then you know where a diagnostic improvement would have to go.
