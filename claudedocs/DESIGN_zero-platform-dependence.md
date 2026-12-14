# Design: Zero Platform-Dependent Code ("runs out of the box on every OS")

Status: **proposal, not implemented** · Date: 2026-12-13 · Supersedes the tier model (T1/T2,
container tier) in `DESIGN_portable-platform-and-depth-roadmap.md`; the content waves and docs
architecture in that document still apply, subject to §7.

## 1. Requirement, made testable

> Any machine with only a JDK 25 installed — Windows, macOS or Linux, x64 or arm64 — can clone the
> repo and run `mvnw verify` to **green, with zero failed and zero skipped tests**, and every
> documented command works as written in any shell.

"Platform-dependent code" is defined as any code path whose availability or behaviour depends on
the OS, CPU architecture, installed native libraries, a C toolchain, a shell, privileges, or
host hardware/memory size. A fourth axis is not OS but behaves the same way and is treated the same
way: **which JVM build** runs it (e.g. Shenandoah is absent from some builds).

Rule that falls out of this: **the code may observe the host (print it), but may never branch on it
or require it.** No tiers, no opt-in profiles, no containers required.

## 2. Evidence: what actually happens today on a Windows host

I ran `mvn -B -fae test` on this machine (Windows 10, `core.autocrlf=true`, JDK 25). Not inferred —
observed:

| Module | Result | Cause |
|---|---|---|
| concurrency-jmm, -jcstress, language-evolution(+bench), compiler-tooling(+profilers) | pass | already portable |
| jvm-internals | **1 failure** — `GcMultiCollectorSmokeTest.shenandoahRunsCleanly…` | `-XX:+UseShenandoahGC` → "VM Option … not supported" on this JDK build (JVM-build axis, not OS) |
| native-interop | **8 failures** | 6× `ZlibCodecTest`: `Cannot open library: libz.so.1`; 2× `NativeErrnoTest`: `NoSuchElementException` — libc `open` is not in the Windows default lookup |
| native-interop-bench | **not built** (skipped by the reactor after the failure above) | pom runs `sh` + `gcc … -lz`, includes `${java.home}/include/linux`, writes `libjniz.so` |
| production-jvm-engineering | reports success, but **4 of 10 tests skipped** | `assumeTrue(cgroupsAvailable())` — green build, 3 `ContainerCgroupTest` + `FlightDeckSmokeTest` proved nothing |

Checked and **not** a problem here (so not designed around): `spotless:check` passes despite
`autocrlf=true` and no `.gitattributes`; `exec:exec` launches fine on Windows. (A `.gitattributes`
with `eol=lf` is still a cheap guard and is included, labelled preventive.)

Also observed: `java -version` = OpenJDK 25.0.1 while Maven runs on GraalVM CE 25.0.2. Module poms
use `<executable>java</executable>` (resolved from `PATH`), so `exec:exec` can run a *different JDK*
than Maven/Surefire — a hidden host dependence (§4-D).

## 3. Full dependency inventory and decision per item

Decision key: **R** remove, **S** substitute with portable code, **P** pin/parametrize.

| ID | Code | Dependency | Decision |
|---|---|---|---|
| D1 | `production-jvm-engineering/ContainerCgroup`, its test, `FlightDeckSmokeTest`, `ContainerCgroup.main` | cgroup **v1** paths under `/sys/fs/cgroup`, root, `bash -c`, `exec java` | **R + S** (§4-A) |
| D2 | `native-interop/exercise/ZlibCodec`, `ZlibCodecTest` | `libz.so.1` (no zlib on stock Windows/macOS under that name) | **R + S** (§4-B) |
| D3 | `native-interop/exercise/NativeErrno`, test | libc `open()`; Windows has no `open` in the default lookup (observed) | **S** (§4-B) |
| D4 | `native-interop-bench/` (`jni_zlib.c`, `JniZlib`, pom `sh`/`gcc`/`-lz`/`linux` include/`.so`) | C toolchain, zlib headers, Linux-only artifact | **R + S** (§4-B) |
| D5 | `Strlen`, `QsortStructs` | `JAVA_LONG` used for C `size_t` — correct on 64-bit only | **S**: canonical `size_t` layout from the linker |
| D6 | `MappedRing` default `/dev/shm/ring.bin`; `native-interop/pom.xml` `ring.path` | Linux tmpfs path | **S**: default under `java.io.tmpdir` / `${project.build.directory}` |
| D7 | `jvm-internals/GcMultiCollectorSmokeTest` (+README) | Shenandoah present in the JVM build | **S** (§4-C) |
| D8 | every module pom: `<executable>java</executable>` | `PATH` JDK ≠ Maven JDK | **S** (§4-D) |
| D9 | `LayoutProbe`, `EscapeProbe`, `StoreBuffering`, JMH/Vector modules | host RAM (default heap = ¼ RAM → compressed-oops on/off), core count, SIMD width, JIT timing | **P**: pin VM flags; assert invariants, never observed hardware effects (§4-E). *Reasoned from HotSpot behaviour, not observed failing here.* |
| D10 | READMEs (`/tmp`, `$(find ~/.m2 …)`, `\` continuations, `-Xlog:file=/tmp/…`) | POSIX shell | **S**: Maven exec ids only (§4-F) |
| D11 | `language-evolution/docs/Valhalla.java.reference` | Valhalla JDK build | already an inert reference file; **keep, docs-only** |

Already portable and unchanged: tests that fork a child JVM via `Path.of(java.home,"bin","java")`
(`TimingAgentTest`, `AgentProcessSupport`, `AllocationBenchmarkSmokeTest`, `MappedRingTest`) — they
passed on Windows. Note `GcMultiCollectorSmokeTest` is the one that does not (D7).

## 4. Replacements

### A. Container ergonomics without cgroups (D1)

Replace *how the constraint is applied*, keep *what is learned*.

- New `ContainerProfile(cpus, maxRamBytes)` → child-JVM arguments
  `-XX:ActiveProcessorCount=<cpus> -XX:MaxRAM=<bytes>`. No kernel, no root, no shell.
- **Empirically checked on this machine** (`-XX:+PrintFlagsFinal`):

  | Flags | Collector | MaxHeapSize | Matches a real container? |
  |---|---|---|---|
  | `ActiveProcessorCount=1 MaxRAM=512m` | Serial | 128 MiB (=¼) | yes (same as the existing test's expectation) |
  | `ActiveProcessorCount=2 MaxRAM=2g` | G1 | 512 MiB (=¼) | yes |
  | `ActiveProcessorCount=1 MaxRAM=4g` | Serial | 1 GiB | yes |
  | `ActiveProcessorCount=4 MaxRAM=512m` | **G1** | 128 MiB | **no** — a real 512 MB container fails HotSpot's "server-class machine" memory threshold and picks Serial |

  So the flags faithfully reproduce **CPU-driven collector choice and heap sizing**, but **not** the
  memory-threshold part of collector selection (the threshold reads physical/container memory, which
  `MaxRAM` does not override on this host).
- Therefore the lesson is split honestly:
  1. `GcSelectionModel` — a pure function `(cpus, memory) → collector` implementing HotSpot's
     documented rule, with the source location cited in Javadoc; unit-tested by table. Labelled "model
     of the rule, not an observation".
  2. Empirical child-JVM tests for what *is* reproducible (rows 1–3 above), asserting via
     `ErgonomicsProbe` as today.
- **CFS throttling (`Spinner`, `cpu.stat`)** is Linux-kernel behaviour and has no portable live
  equivalent. Decision: **remove the live demo**; keep a *recorded* `cpu.stat` transcript in the docs
  and a pure `CpuStatParser` tested against that recorded text. The lesson text remains; the
  claim "run it and watch the kernel throttle" goes. (Optional: an in-process token-bucket *model*,
  clearly labelled a model.)
- `FlightDeckSmokeTest` only used the cgroup to confine the service; it becomes
  `ContainerProfile(1, 512 MiB)` + `-XX:+UseG1GC`, unchanged assertions → runs everywhere, no skip.

### B. Native interop that exists on every OS (D2–D5)

Constraint: no third-party native library exists on all three OSes, and compiled JNI needs a C
toolchain. The only native code guaranteed everywhere is the **C runtime** that
`Linker.nativeLinker().defaultLookup()` exposes. So:

- **Delete** `ZlibCodec`, `JniZlib`, `jni_zlib.c`, and the pom's `sh`/`gcc` execution.
- **New exercise `LibcCodec`-style binding** (name TBD) over C-runtime functions present on Linux,
  macOS and Windows (UCRT): `strtoll` (out-pointer parameter), `snprintf` (variadic —
  `Linker.Option.firstVariadicArg`), `bsearch`/`qsort` (upcalls), `memcpy`. It preserves every
  lesson the six `ZlibCodecTest`s encode: arena-scoped lifetime, use-after-close rejected,
  cross-thread access to a confined arena rejected, out-of-bounds caught not crashed, empty input,
  native error → typed Java exception.
- **`NativeErrno`**: capture `errno` around `strtoll` on an out-of-range string (ERANGE = 34 in
  glibc, macOS libc and UCRT). The `open()`-on-a-missing-path example is dropped (observed missing on
  Windows). Spike item: confirm `Linker.Option.captureCallState("errno")` behaviour on all three.
- **`size_t`/`long` portability (D5)**: use `linker.canonicalLayouts()` for `size_t` instead of
  `JAVA_LONG`; add a short lesson on LP64 vs LLP64 (C `long` is 4 bytes on Windows, 8 on Linux/macOS)
  — a genuine "deep concept" that the old zlib code hid.
- **`native-interop-bench`** keeps JMH (pure Java, annotation processor, portable) but loses the JNI
  baseline. New benchmark: *cost of crossing the boundary* with FFM only — normal downcall vs
  `Linker.Option.critical` vs a bound `MethodHandle` to a Java method, plus copy-in/copy-out vs
  direct segment access. Spike item: whether a portable JNI-backed JDK method makes a fair JNI
  reference; if not, FFM-only. The earlier "FFM ~4× slower than JNI" finding stays in the README as a
  **recorded historical result with its host stamp**, not as a reproducible claim.
- Lost, to be confirmed by the owner: "bind a *real third-party* library" and the live JNI
  comparison. Both survive as prose + recorded numbers.

### C. Collector availability is JVM-build, not OS (D7)

Shenandoah is unsupported on the JDK build used here. Same treatment as any host dependence, but
without skipping:

- `JvmFlags.supports("UseShenandoahGC")` determined by forking `java -XX:+UseShenandoahGC -version`
  once (exit code), memoised.
- The test **always asserts something**: supported → run the workload and check the Shenandoah log
  grammar (as now); unsupported → assert the JVM rejects the flag with the expected diagnostic.
  Both branches count as a pass; neither is a skip. G1, ZGC (generational by default in 25) and
  Parallel/Serial run unconditionally on every build.
- Log files go to `Files.createTempFile`, never `/tmp`.

### D. Launching the right JVM (D8)

- Spike: `<executable>${java.home}/bin/java</executable>` in the shared `pluginManagement`
  (one place, not 8 poms), verified on Windows (no `.exe`). Fallback if the exec plugin cannot
  resolve it: a tiny `Launch` main (in the shared support module) run via `exec:java`, which forks
  `Path.of(System.getProperty("java.home"), "bin", "java")` — the mechanism the tests already use.
- Add `maven-enforcer` (`requireJavaVersion` ≥ 25) and print `java.vendor`/`java.version` first
  thing in every runnable.
- Add `mvnw` + `.mvn/wrapper` so the Maven version is also pinned.

### E. Pin the variables, assert invariants (D9)

- Every demo/test that depends on heap size, GC, processor count or object layout passes explicit
  flags (`-Xmx`, `-XX:+UseG1GC`, `-XX:ActiveProcessorCount`, `-XX:+UseCompressedOops`,
  `-XX:+UseCompactObjectHeaders` …) via the shared launcher instead of inheriting host defaults.
- Tests assert **invariants** (what the JMM/JLS/JVMS guarantees, exact byte layouts under pinned
  flags); hardware- and timing-dependent observations (litmus reorder frequency, allocation trend in
  `EscapeProbe`, JMH absolutes) are **printed with a host stamp and never asserted**. Observation of
  JIT behaviour moves to JFR events (`jdk.Compilation`, `jdk.Deoptimization`), which are
  OS-independent.

### F. One command syntax everywhere (D10)

READMEs show only `mvnw -pl <module> exec:exec@<id>` (named executions in the poms). No `/tmp`,
`$(...)`, backslash continuations, or `export`. Any lesson that genuinely needs a POSIX tool becomes
prose with a recorded transcript.

## 5. Making it stay true: enforcement

New small module `build-guards` (JUnit only, plain Java, runs in `mvnw verify` on every OS):

1. **Source guard** — scans every `src/**` and `pom.xml` and fails on: `"/proc`, `"/sys/`, `"/dev/`,
   `"/tmp`, `.so"`/`.dll"`/`.dylib"` literals, `"bash"`/`"sh"`/`"cmd"` as process names, `gcc`,
   `os.name`/`File.separator` branching, `System.loadLibrary`/`System.load`, hard-coded absolute
   paths, `<executable>sh`. Allow-list file with a written justification per entry (default empty).
2. **No-skip guard** — a JUnit `TestExecutionListener` (ServiceLoader-registered) that fails the
   build if any test is skipped or aborted; `Assumptions.*`, `@Disabled`, `@EnabledOnOs`,
   `@DisabledOnOs` banned by the source guard. This closes the "green but proved nothing" hole
   (4 of 10 tests in Phase 6 today).
3. **No CI (owner decision).** Enforcement is the two guards above, run by `./mvnw verify` on
   whatever machine the learner uses. Consequence: cross-OS correctness is only as verified as the
   machines someone has actually run it on — currently Windows x64 only.
4. **Commit order = red→green**: add the guards first; they must fail on exactly the inventory in §3
   before any fix lands, which validates the guard itself.

## 6. Effect on the earlier design

| Earlier element | Now |
|---|---|
| Tiers T1/T2, `-Pfull`, strict mode | dropped — one tier |
| Dockerfile/devcontainer as the "canonical host" | **removed** — with one portable tier it has no purpose (owner confirmed not needed) |
| `platform-support` with `HostProfile`/`Capability`/`@RequiresCapability` | shrunk to `ForkedJvm`, `JvmFlags` (JVM-build probe), `ContainerProfile`, host *stamp* (print-only). No capability branching |
| Wave C/D content (real cgroup v2, `perf`, `strace`, NUMA, containerised OpenJDK build) | cannot ship as code; may exist as **docs-only "Linux field notes"** with recorded transcripts. Phase 7's JDK-build work likewise docs-only unless a portable route is found |
| Docs architecture (§5), Wave A/B content | unchanged and fully compatible (all pure Java) |

## 7. Honest costs and limits

- **Lessons lost as runnable code**: live CFS throttling, a real third-party native library (zlib),
  and a live JNI-vs-FFM comparison. Replaced by models, recorded transcripts and FFM-only
  benchmarks. This is the price of the requirement, not a side effect.
- **Container emulation is partial** (§4-A table, row 4): memory-threshold GC selection is modelled,
  not reproduced.
- Only one host (Windows x64) was exercised. Linux/macOS/arm64 correctness of the replacements is
  *expected* (they use only JDK APIs and C-runtime symbols) but is unconfirmed until someone runs
  `mvnw verify` there; there is no CI to do it.
- Spikes still to run before implementation: exec plugin with `${java.home}/bin/java` on Windows;
  `captureCallState("errno")` and `canonicalLayouts()` on the three OSes; whether a fair
  JNI-backed reference exists for the benchmark.

## 8. Delivery order

1. Guards (`build-guards`) + `mvnw` + enforcer + `.gitattributes` — expect red matching §3.
2. Launcher fix (D8) and `ForkedJvm`/`JvmFlags` (shared support).
3. D7 (Shenandoah), D6 (MappedRing path), D10 (READMEs) — small, independent.
4. D1 (container profile + model + recorded transcript), D5.
5. D2–D4 (libc exercise, errno, bench rewrite).
6. Flip guards to blocking; then resume content waves.

## 9. Decisions needed from the owner

(Resolved: Shenandoah = detect and assert both outcomes; Docker/devcontainer = removed; CI = none;
arm64 matrix = moot.) Remaining:

1. Accept removing zlib (our binding hard-codes the Linux name `libz.so.1`; the library itself is
   cross-platform), the JNI baseline and the live CFS-throttling demo (kept as docs and recorded
   results), per §7?
