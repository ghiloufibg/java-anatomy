# Design: A Portable Platform with Deeper JVM Internals Coverage

Status: **proposal, not implemented** · Date: 2026-12-13 · Scope: whole reactor (`seven-rungs-parent`)

> **Partly superseded** by `DESIGN_zero-platform-dependence.md`: the owner then required *no*
> platform-dependent code at all, so the T1/T2 tiers and container tier below are replaced by a
> single portable tier. §5 (docs) and §6 Waves A–B still stand.

Goal, restated from the request: (1) add more deep Java concepts, examples, documentation and
"things to know" about JVM internals, and (2) make the repo a **cross-platform** learning platform
by removing hidden dependence on the host machine.

---

## 1. What the repo is today (evidence)

- 10 Maven modules, ~96 Java files, one module per roadmap phase, Phases 1–6 built, Phase 7 not.
- Each phase follows a strong template: "read in order" primary sources → 3 graded examples
  (medium / hard / guru) → an exercise → honest "what I found / what I corrected" notes.
  **This template is the repo's best asset; the design preserves it.**
- Build: JDK 25 (`maven.compiler.release=25`), Spotless/google-java-format enforced at `verify`.
- Missing: no CI config, no Maven wrapper, no Dockerfile/devcontainer, no top-level docs index.

## 2. Host-dependence inventory

Found by reading/grepping the sources; I have **not** run the build on this Windows host, so the
"breaks on" column is derived from the code, not observed.

| # | Where | Host assumption | Breaks / degrades on |
|---|---|---|---|
| H1 | `native-interop-bench/pom.xml` (gcc execution), `src/main/c/jni_zlib.c` | `gcc`, `-lz`, `${java.home}/include/linux`, output `libjniz.so` | Windows, macOS (and any host without gcc + zlib headers) — build fails, not skips |
| H2 | `native-interop/.../ZlibCodec` | `SymbolLookup.libraryLookup("libz.so.1", …)` | Windows (`zlib1.dll` absent), macOS (`libz.dylib`) |
| H3 | `native-interop/.../NativeErrno` | libc `open()` + errno convention | Windows (`_open`, `GetLastError`) |
| H4 | `native-interop/pom.xml`, `MappedRing` | default `ring.path=/dev/shm/ring.bin` | Windows/macOS (no `/dev/shm`) |
| H5 | `production-jvm-engineering/.../ContainerCgroup` | writes `/sys/fs/cgroup/cpu/<name>` and `/memory/<name>` (**cgroup v1 layout**), needs root | Windows/macOS; **also modern Linux, which is cgroup v2 by default** |
| H6 | `ContainerCgroupTest`, `FlightDeckSmokeTest` | `assumeTrue(...)` skip when capability missing | Silent skip ⇒ green build that proved nothing |
| H7 | `jvm-internals` `GcMultiCollectorSmokeTest`, README | `-XX:+UseShenandoahGC`; `-Xlog:file=/tmp/...` | Shenandoah absent in some vendor builds; `/tmp` on Windows |
| H8 | Module READMEs | bash-isms: `$(find ~/.m2 …)`, `/tmp`, `\` continuations | PowerShell/cmd users |
| H9 | `EscapeProbe`, `StoreBuffering`, JMH modules, `Cosine` (Vector API) | JIT timing, **CPU memory model (x86 TSO vs ARM)**, SIMD width (AVX2/AVX-512/NEON), core count | Output varies by hardware; presently documented as prose, not captured |
| H10 | `language-evolution/docs/Valhalla.java.reference` | Valhalla value classes need a special JDK build | Everyone — currently a reference file |
| H11 | Toolchain drift | On this machine `java -version` = OpenJDK 25.0.1 but `mvn -v` = GraalVM CE 25.0.2 | Two JDKs silently in play; results (flags, collectors) can differ |

Takeaway: three different kinds of host dependence are mixed together, and they need different
treatments:

1. **Accidental** (H2–H4, H7, H8, H11): hard-coded paths/names. Fix with abstraction.
2. **Essential-but-simulatable** (H5, part of H9): the *concept* is OS-independent, only the demo
   needs the host. Fix with a model + recorded fixtures, plus an optional real run.
3. **Essential** (H1, real cgroup throttling, CPU memory-model differences, Valhalla build): the
   host *is* the lesson. Fix with a pinned container/CI runner and by *recording* the host in every
   result so the output is interpretable.

## 3. Design principle: "Hermetic by default, host-specific by declared opt-in"

Every runnable artifact is assigned one **tier**. The tier is declared, tested and shown to the
reader — never inferred from a silent skip.

| Tier | Meaning | Runs on | Failure mode |
|---|---|---|---|
| **T0 Portable** | Pure Java, JDK-only | any OS/arch with JDK 25 | must pass everywhere |
| **T1 Adaptive** | Needs a native library or OS feature, but has a resolver + fallback | any OS; degrades *visibly* | passes, with explicit "fallback used: X" output |
| **T2 Pinned-host** | Needs Linux kernel features, gcc, privileges, special JDK | the project container / CI runner | `mvn -Pcontainer` or `./run` inside container; **fails loudly** if requested but unavailable |

Default `mvn verify` = T0 + T1 on whatever host you have. T2 is opt-in via profile and is the
default inside the container image, so "full platform" = `docker run … mvn -Pfull verify`.

## 4. Architecture

```
                         ┌───────────────────────────────┐
                         │  platform-support  (new module)│
                         │  HostProfile · Capability      │
                         │  @RequiresCapability (JUnit)   │
                         │  ForkedJvm · FixtureTree       │
                         │  ResultEnvelope (host stamp)   │
                         └──────────────┬────────────────┘
          test-jar + lib dependency      │
   ┌───────────┬───────────┬─────────────┼─────────────┬───────────────┐
   ▼           ▼           ▼             ▼             ▼               ▼
concurrency  jvm-internals native-interop language-evo compiler-tooling production-jvm
 (+jcstress)               (+bench)       (+bench)      (+profilers)    -engineering
                                                                           + NEW modules (§6)
```

### 4.1 `platform-support` (new, shared)

Responsibility: one place that answers "what is this host?" and "what may this lesson assume?".

- `HostProfile` — immutable snapshot: OS family, arch, logical CPUs, JDK vendor/version, VM flags,
  cgroup version (`NONE|V1|V2`), container-detected, privilege level, available collectors
  (probed by forking `java -XX:+UseXGC -version`, not by guessing), native-lib availability
  (`libz`, `libc` symbols), SIMD species width.
- `Capability` enum — `NATIVE_ZLIB`, `GCC_TOOLCHAIN`, `CGROUP_V1_WRITE`, `CGROUP_V2_WRITE`,
  `SHENANDOAH`, `ZGC`, `POSIX_SHM`, `FORK_CHILD_JVM`, `ATTACH_API`, `VALHALLA_JDK`, …
- `@RequiresCapability(...)` — JUnit 5 `ExecutionCondition` replacing ad-hoc `assumeTrue` (H6).
  Differences from today: the skip reason is structured, and a build-end report prints a
  **capability matrix** ("12 tests ran, 3 skipped: CGROUP_V2_WRITE missing → run in container").
  `-Dcapabilities.strict=true` turns any skip into a failure (used by the container/CI job).
- `ForkedJvm` — de-duplicates child-JVM launching already present in
  `compiler-tooling-profilers/.../AgentProcessSupport` and `GcMultiCollectorSmokeTest`.
- `FixtureTree` — materialises a recorded directory tree (e.g. a cgroup v1 or v2 hierarchy) under a
  temp dir so code that reads `/sys/fs/cgroup` can be tested without it.
- `ResultEnvelope` — every benchmark/probe prints/writes `{host stamp, jdk, flags, result}`. This is
  how hardware-variable results (H9) become *data to interpret* rather than "your run differs".

Interfaces only are specified here; implementation belongs to `/sc:implement`.

### 4.2 Fixes per inventory item

| # | Treatment | Tier after |
|---|---|---|
| H1 | Gate gcc execution with a Maven profile activated on `<os><family>unix</family>` **and** a probe for `gcc`/`zlib.h`; JNI baseline in container image. Windows/mac users get FFM-only bench with a clear "JNI baseline: T2" notice. Optional later: portable C via `zig cc` | T2 |
| H2 | `NativeLibraryResolver`: ordered candidates per OS (`libz.so.1`, `libz.dylib`, `zlib1.dll`), else clean `Capability.NATIVE_ZLIB` absent. Add a **second T0 binding target present everywhere** (libc/UCRT `qsort`, `strlen`, `getpid`/`_getpid`, `snprintf`) so the FFM lesson (Linker, FunctionDescriptor, upcalls, arenas) is always runnable | T1 |
| H3 | Use `Linker.Option.captureCallState` with the platform's name (`errno` on POSIX, `GetLastError` on Windows); pick `open`/`_open` per OS via resolver. The lesson ("native error conventions don't map to exceptions for free") is *better* with both shown | T1 |
| H4 | Default path = `Files.createTempFile` under `java.io.tmpdir`; `/dev/shm` only when `POSIX_SHM` present and requested. Add a note on page cache vs tmpfs semantics | T0/T1 |
| H5 | **Split the concept from the mechanism.** (a) `ErgonomicsModel` — pure function (cpus, memory, quota) → predicted GC/heap/ergonomics (the "predict, then verify" lesson). (b) Emulation on any OS: `-XX:ActiveProcessorCount=N -XX:MaxRAM=…` makes HotSpot pick the same collector/heap sizing a container would (Serial vs G1 threshold, default max heap = 1/4 RAM). (c) Parser tests against recorded v1 **and v2** fixture trees. (d) Real-cgroup run, now with a v2 writer (`cpu.max`, `memory.max`), only in T2. Real throttling (`Spinner`) stays T2 | T0 + T1 + T2 |
| H6 | Replace by `@RequiresCapability` + strict mode (above) | — |
| H7 | Probe collectors by forking; log files go to `${project.build.directory}`, not `/tmp`; Shenandoah-less JDKs report `SHENANDOAH` absent and the exercise compares G1 vs ZGC vs Parallel instead | T1 |
| H8 | Single cross-platform entry point per runnable: Maven `exec:exec` executions (already used) named by id, so `mvn -pl jvm-internals exec:exec@gc-autopsy` works in any shell. READMEs show Maven commands only; shell snippets only inside "Linux-only" callouts | T0 |
| H9 | Capture, don't hide: `ResultEnvelope` on every probe; litmus/jcstress READMEs get an **expected-outcome table per architecture** (x86-64 TSO forbids some reorderings ARM allows — that is the lesson); Vector API prints species width and assertions are width-agnostic; JIT demos observe via **JFR events** (`jdk.Compilation`, `jdk.Deoptimization`) rather than timing; JMH docs compare ratios, store absolutes only with the host stamp | T1 |
| H10 | New `valhalla-lab` T2 module: container stage that downloads a pinned Valhalla early-access build, plus a T0 fallback that demonstrates the *same* identity/flattening ideas with JOL layouts of records + `==` semantics | T2 |
| H11 | `mvnw` + `.mvn/jvm.config` + Maven Toolchains + `HostProfile` prints JDK vendor/version at the top of every run; `maven-enforcer` pins JDK ≥ 25 and warns on vendor | T0 |

### 4.3 Reproducible environment ("the canonical host")

- `Dockerfile` (pinned base image by digest, JDK 25 from one vendor, `gcc`, `zlib1g-dev`, `jcmd`
  tools, `perf`/`strace` optional) and `.devcontainer/devcontainer.json` so IDE users get it in one
  click.
- `docker compose` service with the cgroup settings the T2 lessons need (`--cpus`, `--memory`,
  `--cap-add` only where unavoidable, documented per lesson). Existing note: image pulls were blocked
  in the original sandbox; keep the "no Docker needed" T0/T1 paths so the repo never *requires*
  Docker for learning, only for the T2 extras.
- GitHub Actions matrix: `{ubuntu, windows, macos} × JDK 25` running T0+T1 with
  `capabilities.strict=false` and uploading the capability matrix; one privileged Linux job running
  `-Pfull` with strict mode; one `linux/arm64` job (native ARM runner or QEMU) so memory-model and
  SIMD differences are exercised, not just described.

## 5. Documentation architecture

Today knowledge lives in per-module READMEs plus Javadoc. Keep that; add a navigable layer on top.

```
docs/
  README.md                 # map of everything; "start here"
  knowledge-map.md          # concept → module → class → primary source → how to observe → how to break
  portability.md            # tier definitions, capability matrix, how to run each tier per OS
  glossary.md               # safepoint, TLAB, card table, nmethod, OSR, deopt, …
  concepts/                 # one "concept card" per topic (template below)
  adr/                      # ADR-0001 hermetic tiers, ADR-0002 platform-support, …
  reading-list.md           # JLS/JVMS sections, JEPs, HotSpot source paths, papers — by phase
```

**Concept card template** (mirrors the repo's existing voice, each card ≤ ~1–2 screens):

1. *One-sentence mental model.*
2. *Where it lives* — JLS/JVMS section, JEP, HotSpot source path (the repo already cites these).
3. *Observe it* — the exact flag/JFR event/jcmd command, and the runnable class in this repo.
4. *Break it* — the failure you can provoke, expected output, which tier.
5. *Version notes* — what changed across JDK 21 → 25 (e.g. lightweight locking, compact headers).
6. *Pitfalls / folklore that is wrong.*
7. *Portability* — tier and per-host differences.

**Docs quality gates** (cheap, automatable, in the spirit of "run it then break it"):
- Link/citation check: every `JEP n` resolves; every cited source path exists in the pinned
  OpenJDK tag.
- Command check: README `mvn` commands extracted and smoke-run in CI (T0/T1 ones).
- Every concept card names a runnable class **or** is labelled "reading only".

## 6. Content roadmap: deeper concepts to add

Principle: each addition follows the existing template, has a runnable artifact that
*observes* the internal (not just describes it), and is tiered. Grouped into waves by value and by
dependency on §4 (waves A–B need nothing from platform-support; later ones benefit from it).

### Wave A — fully portable (T0), extends existing phases

**Phase 1 (`concurrency-jmm`)**
- `VarHandle` access modes (plain/opaque/acquire-release/volatile) and fences; show which litmus
  outcomes each mode permits.
- `ConcurrentHashMap` internals (CAS bin heads, treeification, resize transfer), `LongAdder`/
  `Striped64`, false sharing and `@Contended` (needs `--add-exports`, documented).
- Lock-free structure from scratch (Michael–Scott queue) incl. an ABA demonstration and fix.
- Virtual-thread scheduler internals: carrier pool, continuation yield points, what pins and why
  (extends the existing `PinDemo`).

**Phase 2 (`jvm-internals`)**
- Class init order & `<clinit>` deadlock; verification (`StackMapTable`) via the ClassFile API
  reader; nestmates, bridge methods, lambda/`invokedynamic` desugaring, string-concat indy,
  `switch` pattern codegen — all observable by parsing emitted class files in-process (portable).
- JIT observation through JFR: tier transitions, inlining decisions, deoptimization reasons, OSR.
- Memory: object monitors/locking (post-biased-locking), TLABs, reference types
  (`Soft/Weak/Phantom`, `Cleaner`), compressed oops/class pointers, metaspace growth,
  Native Memory Tracking (`-XX:NativeMemoryTracking`, `jcmd VM.native_memory`) via forked child.
- Startup: CDS/AppCDS and the AOT cache work (verify exact JEP numbers against the JDK 25 JEP index
  before citing).

**New T0 module `jdk-library-internals`** (the "what the standard library really does" rung)
- `HashMap` treeification & resize, `ArrayList` growth, compact strings, `Integer` cache,
  `String.intern`/string table, `Collections`/`List.of` immutable variants, `Optional`/`Stream`
  fusion — each with an observation (reflection/JOL/JFR) and a "break it".

**New T0 module `language-spec-lab`**
- JLS puzzles with executable proofs: overload resolution, generics erasure and heap pollution,
  definite assignment, evaluation order, `switch` exhaustiveness, record/enum/sealed class-file
  shapes. Each puzzle cites the JLS section and asserts the class-file evidence.

### Wave B — observability and diagnosis (T0/T1; uses fork + Attach API)
- `production-observability` additions: `jcmd`/`jstack`/`jmap` equivalents via Attach API on a
  self-forked child JVM; heap-dump parsing for a leak (classic `ThreadLocal`/listener leak);
  safepoint/time-to-safepoint measurement; thread-dump reading; deadlock detection.
- GC exercise expanded: add Parallel/Serial, and make `GcLogParser` collector-aware (the README
  already documents it is deliberately G1-only — natural next step, uses the three grammars table).

### Wave C — host-sensitive (T1/T2, requires §4)
- Memory-model by architecture: litmus + jcstress result tables for x86-64 vs arm64 (CI matrix).
- Vector API by SIMD width; JMH ratio baselines with host stamps.
- Container ergonomics: model + emulation (T0/T1) + real cgroup v2 (T2).
- Linux-only extras (T2, container): `perf` + `-XX:+PreserveFramePointer` flame graphs, `strace` of
  JVM startup, transparent huge pages / `AlwaysPreTouch`, NUMA flags.

### Wave D — contribute rung (Phase 7, T2 only)
- Containerised JDK build (`configure` + `make images`), running `jtreg` and HotSpot gtests, adding
  a trivial flag/intrinsic and observing it with `-XX:+PrintFlagsFinal`. Entirely containerised so
  it never touches the learner's host toolchain.

## 7. Validation of the design against its goals

| Goal | How the design meets it | Residual risk |
|---|---|---|
| "More deep concepts/examples" | Waves A–D, each with runnable observation + citations | Content volume is large; waves are independently shippable |
| "More docs & knowledge" | §5 index, concept cards, knowledge map, glossary, ADRs | Cards can rot — mitigated by link/command checks in CI |
| "Full cross-platform, no hidden host dependence" | Tiers + `HostProfile` + strict mode + container + OS×arch CI matrix | T2 content is *not* portable by nature; it is made reproducible instead of portable |
| Preserve repo identity | Same template (read → 3 rungs → exercise → corrections) | — |
| Scope discipline | `platform-support` is one small module, no frameworks | Don't grow it into a test framework |

Honest limits:
- Some lessons cannot run on Windows/macOS hosts natively (real cgroups, `perf`, a Valhalla JDK).
  The design makes that explicit and reproducible; it does not pretend otherwise.
- Behaviour differs between JDK vendors/versions; the design pins one JDK for T2 and records the JDK
  in every result. A multi-JDK matrix (21 vs 25) is possible later and is itself good content.
- Nothing here was built or run; the inventory comes from static reading of the repo.

## 8. Suggested delivery order (dependencies, not time estimates)

1. **Foundation** — `mvnw`, enforcer + toolchain, `platform-support` (`HostProfile`, `Capability`,
   `@RequiresCapability`), convert existing `assumeTrue` sites, fix H2/H3/H4/H7/H8.
2. **Reproducibility** — Dockerfile/devcontainer, CI matrix, capability-matrix artifact.
3. **Docs spine** — `docs/` index, knowledge map, portability page, ADRs; backfill cards for
   existing phases (cheap, high value).
4. **Wave A content** (parallelisable across modules), then Wave B.
5. **H5 split** (model + emulation + v2 writer) and H1/H9 handling, then Wave C.
6. **Wave D / Phase 7**.

## 9. Open decisions for the owner

1. Is Docker acceptable as the *only* path for T2 extras, given the repo keeps working without it?
2. JDK policy: pin a single vendor/JDK 25, or support a 21/25 matrix?
3. New modules vs growing existing ones — recommendation: new modules for new subject areas
   (`jdk-library-internals`, `language-spec-lab`, `valhalla-lab`), extend existing modules for
   deepening an existing phase.
4. Should CI failures on a capability skip be strict only in the container job (recommended) or
   everywhere?
