# Seven Rungs to the JVM

A phase-by-phase, run-it-then-break-it roadmap for going from "writes correct, idiomatic Java"
to being able to explain *why* the JVM runs the way it does — reading the JLS, the JVMS, JEPs and
the HotSpot source as primary sources, not tutorials.

The whole roadmap has seven phases; this repository currently implements:

- **Phase 1 — Concurrency internals and the Java Memory Model** (`concurrency-jmm`, `concurrency-jmm-jcstress`)
- **Phase 2 — JVM internals: loading, JIT, escape analysis, GC, bytecode** (`jvm-internals`)
- **Phase 3 — The Foreign Function & Memory API and native interop** (`native-interop`, `native-interop-bench`)
- **Phase 4 — Language evolution: patterns, sealed types, Valhalla, the Vector API** (`language-evolution`, `language-evolution-bench`)
- **Phase 5 — Compiler and tooling craft: processors, agents, bytecode** (`compiler-tooling`, `compiler-tooling-profilers`)
- **Phase 6 — Production JVM engineering: JFR, GC tuning, containers** (`production-jvm-engineering`)

Phase 7 (contributing to OpenJDK) is not built yet; it will land as its own module(s) the same
way Phases 1 through 6 did.

Beyond the phases there are five support modules:

- [`build-guards`](build-guards/README.md) — fails the build on platform-dependent code and broken doc links
- [`jvm-testkit`](jvm-testkit/README.md) — starting child JVMs portably, with a real timeout
- [`jdk-library-internals`](jdk-library-internals/README.md) — what `HashMap`, `ArrayList`, `String` really do
- [`language-spec-lab`](language-spec-lab/README.md) — JLS puzzles proven by javac diagnostics and class files
- [`docs/`](docs/README.md) — knowledge map, concept cards, glossary, ADRs, field notes

## Toolchain

One Maven reactor, one module per phase, Google Java Format enforced (not requested) via
Spotless:

```
mvn -q spotless:apply   # rewrite every file to Google Java Style
mvn -q verify            # compile every module, re-check formatting, run the fast test suites
```

## Documentation

Lookup docs live in [`docs/`](docs/README.md): a knowledge map (concept → class → primary
source → how to observe it), concept cards, a glossary, a reading list and decision records.

## Runs on every OS, by rule

The only thing you need installed is **JDK 25** (and Maven; the build refuses older JDKs). There
is no C toolchain, no native library to install, no Docker, no root, and no shell-specific
command anywhere — every command in these READMEs is a `mvn` command that behaves the same in
PowerShell, cmd, bash and zsh.

That is enforced, not hoped for: the first module in the reactor, `build-guards`, scans every
other module's sources, poms and READMEs and fails the build on OS paths, native-library file
names, shells, `gcc`, skipped tests, locale-dependent number formatting (`1.5` vs `1,5`), and
default-charset use. A line that genuinely needs an exception carries `platform-ok: <reason>`.
Code may *observe* the host (print it); it may never branch on it or require it. Hardware-dependent
results (JIT timing, SIMD width, CPU memory model) are printed, never asserted.

An unformatted file fails `verify` the same way a failing test would — run `spotless:apply`
first if that happens.

## Phase 1 — Concurrency and the JMM

See [`concurrency-jmm/README.md`](concurrency-jmm/README.md) for the three graded examples (store-buffering litmus
test, an AbstractQueuedSynchronizer-based phase gate, structured concurrency + scoped values) and
[`concurrency-jmm-jcstress/README.md`](concurrency-jmm-jcstress/README.md) for the phase's exercise: a jcstress
suite plus a hand-rolled writer-preferring read/write lock.

## Phase 2 — JVM internals

See [`jvm-internals/README.md`](jvm-internals/README.md) for the three graded examples (class-loader identity,
watching C2's escape analysis delete an allocation, JOL object-layout/header inspection), a
footprint comparison that forks one JVM per flag set (compact object headers, compressed oops and
class pointers, object alignment) at normal / medium / high live-set sizes and measures the heap
each saves or costs, and the
phase's exercise: a "GC autopsy kit" — an allocation-heavy workload run under G1, generational ZGC
and Shenandoah, and a from-scratch parser turning raw `-Xlog:gc*` output into pause histograms,
concurrent-cycle timelines and heap-occupancy curves.

## Phase 3 — FFM and native interop

See [`native-interop/README.md`](native-interop/README.md) for the three graded examples (a libc downcall, a
struct-and-upcall `qsort()` binding, a cross-process ring buffer on a mapped file) and
[`native-interop-bench/README.md`](native-interop-bench/README.md) for the phase's exercise: a hand-written
binding over the C runtime (out-pointers, a variadic call, `errno`) and a JMH benchmark of what
crossing the native boundary costs — including a factual correction about `Linker.Option.critical`.

## Phase 4 — Language evolution

See [`language-evolution/README.md`](language-evolution/README.md) for the three graded examples (a sealed-type
algebraic simplifier, Vector API cosine similarity, and the guru rung's honest substitute for a
Project Valhalla value class this sandbox cannot build) and
[`language-evolution-bench/README.md`](language-evolution-bench/README.md) for the phase's exercise: a typed
interpreter with a sealed AST, evaluated by both a scalar and a Vector API backend, benchmarked
against each other with JMH.

## Phase 5 — Compiler and tooling craft

See [`compiler-tooling/README.md`](compiler-tooling/README.md) for the three graded examples (an annotation
processor generating a builder at compile time, a `java.lang.instrument` agent rewriting bytecode
with the ClassFile API, and forging a class with `invokedynamic` and a hidden class) and
[`compiler-tooling-profilers/README.md`](compiler-tooling-profilers/README.md) for the phase's exercise: the same
allocation-counting profiler implemented three times — ClassFile API, ASM, Byte Buddy — including
real ASM/Byte Buddy version corrections for JDK 25 and a genuine `VerifyError` bug found and fixed
in the Byte Buddy implementation once tests were redesigned to fork real child JVMs, plus the
agent put to work: crediting each JVM flag's predicted heap saving to the code that allocates the
objects, including the half the JDK allocates on that code's behalf, traced back through JFR
old-object samples - on a restarted application or, attaching at runtime, on one already running.

## Phase 6 — Production JVM engineering

See [`production-jvm-engineering/README.md`](production-jvm-engineering/README.md) for the three graded examples (a
custom JFR event, live GC/allocation/contention signals via JFR event streaming, and predicting a
JVM's GC/heap ergonomics from container limits), a CDS / AppCDS / AOT-cache comparison measuring
startup time and Metaspace per class-sharing mode, and the phase's exercise: a small HTTP service with a
JFR-streaming "flight deck" sidecar, run under G1, generational ZGC and Shenandoah, including a
real `EventSettings` API correction, container ergonomics reproduced on any OS with
`-XX:ActiveProcessorCount`/`-XX:MaxRAM` (and an honest note on what those flags cannot reproduce),
and a runbook mapping real symptoms to real events, fields and flags.
