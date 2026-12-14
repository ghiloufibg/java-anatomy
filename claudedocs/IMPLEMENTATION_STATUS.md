# Implementation status vs. the two design documents

Date: 2026-12-13. Verified on **Windows 10 x64, JDK 25 (GraalVM CE 25.0.2 running Maven)** only.
Linux, macOS and arm64 are unverified (no CI, by decision).

Legend: ✅ done and tested here · 📖 done as reading-only docs by design · ⚠️ done with a stated
deviation · ❌ not done.

## `DESIGN_zero-platform-dependence.md`

| Item | Status | Notes |
|---|---|---|
| D1 cgroup code → `ContainerProfile` + `GcSelectionModel` + `CpuStatParser` | ✅ | live CFS demo removed by decision; recorded run kept as a test fixture |
| D2–D4 zlib / `open()` / JNI+gcc → C-runtime `CRuntime`, FFM-only bench | ✅ | `Linker.Option.critical` correction made |
| D5 `size_t` from `canonicalLayouts()` | ✅ | |
| D6 `/dev/shm` → temp dir | ✅ | |
| D7 Shenandoah → assert both outcomes | ✅ | GraalVM refuses it; the "supported" branch is therefore **not executed on this machine** |
| D8 `${java.home}/bin/java` launcher + enforcer | ✅ | |
| D9 pin variables, assert invariants | ✅ | existing tests already did; new ones follow ADR 0003 |
| D10 portable README commands | ✅ | `exec:exec@id` runs in `jvm-internals` |
| D11 Valhalla reference file | ✅ | left as an inert reference file |
| `build-guards` source guard | ✅ | stronger than designed: also locale + charset rules |
| No-skip guard | ⚠️ | implemented as a **static ban** on skip mechanisms, not the runtime listener in the design (JUnit swallows listener exceptions); tests report 0 skipped |
| CI matrix | ❌ by decision | owner: "no need for CI" |
| Docker / devcontainer | ❌ by decision | removed from the design |
| `mvnw`, `.gitattributes`, enforcer | ✅ | |

## `DESIGN_portable-platform-and-depth-roadmap.md` (content)

| Wave | Item | Status |
|---|---|---|
| A / Phase 1 | VarHandle access modes | ✅ `AccessModes` |
| A / Phase 1 | `ConcurrentHashMap` internals, `LongAdder`/`Striped64` | ✅ `LibraryInternals` |
| A / Phase 1 | lock-free queue + ABA | ✅ `MichaelScottQueue`, `AbaDemo` |
| A / Phase 1 | virtual-thread scheduler internals | ✅ `VirtualThreadScheduler` |
| A / Phase 1 | false sharing | ✅ `FalseSharing` (manual padding; `@Contended` itself not used: it needs `--add-exports` and `-XX:-RestrictContended`). The effect is hardware/scheduler dependent: a first 2-thread version showed none and was not claimed; ratios are printed, never asserted |
| A / Phase 2 | class init order and deadlock | ✅ |
| A / Phase 2 | verification / `StackMapTable`, nestmates, lambda/indy, string concat, pattern switch | ✅ in `language-spec-lab` (`ClassFileEvidence`) |
| A / Phase 2 | JIT tiers/deopt via JFR | ✅ `JitWatch` |
| A / Phase 2 | TLABs | ✅ `TlabWatch` (JFR events) |
| A / Phase 2 | locking internals (mark-word lock states, inflation) | ❌ not built: reading the mark word reliably needs JOL/Unsafe tricks I did not want to depend on |
| A / Phase 2 | reference types, `Cleaner` | ✅ |
| A / Phase 2 | compressed oops/class pointers | ✅ already covered by `LayoutProbe`; no new code |
| A / Phase 2 | metaspace, NMT | ✅ `NativeMemoryProbe` |
| A / Phase 2 | CDS / AppCDS | ✅ `CdsProbe` + test (dynamic archive; found that directory classpaths are not archived). The newer AOT cache work is ❌ not covered |
| A | `jdk-library-internals` module | ✅ (HashMap, ConcurrentHashMap, ArrayList, String coder, Integer cache, interning, immutable collections, LongAdder) |
| A | `language-spec-lab` module | ✅ (overload resolution, evaluation order, definite assignment, erasure, exhaustiveness, record/enum/sealed shapes) |
| B | Attach API, deadlock detection, leak histogram + heap dump, safepoints | ✅ `production-jvm-engineering` |
| B | heap-dump parsing | ✅ `HprofReader` (per-class instance and shallow-byte counts from the dump alone); no reference graph / dominator tree |
| B | collector-aware GC parser | ⚠️ `CollectorAwareGcLog` covers pauses for all collectors; the G1-specific `GcLogParser` is unchanged; Shenandoah covered by a recorded line, not a live run |
| C | memory model by architecture | 📖 `field-notes` (only x86-64 observed; ARM from manuals) |
| C | Vector API by SIMD width | ✅ `SpeciesProbe` |
| C | real cgroup v2, `perf`, `strace`, NUMA, THP | 📖 `field-notes/linux-kernel-features.md` (not executed) |
| D | contributing to OpenJDK (Phase 7) | 📖 `field-notes/openjdk-contributing.md`; details should be checked against the current Developers' Guide |
| Docs | index, knowledge map, glossary, reading list, 14 concept cards, 4 ADRs, field notes, link check | ✅ |
| Docs | README command check | ⚠️ `ReadmeCommandsTest` checks statically that every documented `mvn -pl ...` command names an existing module, main class and named execution; it does **not run** them |
| Docs | citation check that cited HotSpot source paths exist | ❌ not built |
| Shared | `ForkedJvm` helper | ⚠️ shared as source via `build-helper` (a reactor dependency broke `-pl` commands; see ADR 0004) |

## Verified since the first status
- The JIT card's flag claims were run: `-Xint` (0 compilations), `-XX:TieredStopAtLevel=1` (C1 level 1 only), `-XX:-TieredCompilation` (C2 at level 4; on GraalVM the default top tier is `jvmci`).

## Known weak points
- Several documented claims come from the author's knowledge, not a run: cgroup v2 file names, ARM memory-model entries, the
  Phase 7 process, JEP titles in the reading list.
- `AttachDiagnostics` is verified on Windows only; the JDK uses different transports elsewhere.
- Reflection-based tests depend on private JDK field names (ADR 0003): a future JDK may break them,
  with a message naming the field.
- Timing-based tests (`ReferenceKinds`, `JitWatch`) use bounded polling, but a heavily loaded machine
  could still exceed their limits.
- JEP version numbers in the CDS card and the reading list were not verified.
- `FalseSharing`'s ratio varied between 1.0x and 3.1x across runs on one machine.

## Integration with `origin/main` (2026-12-14)

`origin/main` had ~15 commits of another contributor's work (CDS/AOT startup comparison, JVM
footprint estimator, runtime attribution). Merging surfaced what the new guards were built for:

- ~45 platform-dependent constructs in code written without the guards (locale-less formatting,
  `java` resolved from `PATH`, POSIX-only README commands, `/opt` and `/srv` literals, an `assumeTrue`
  skip). Fixed; none of the changes alter behaviour except making output locale-independent.
- **A gap in my own guard**, found only because of that code: `.formatted(...)` was not caught. It is
  banned now.
- Three tests depend on the JVM build, not the OS (`jvmci` = GraalVM): the AOT-cache coverage floor
  and two heap-vs-JOL tolerances. They are build-aware, strict elsewhere, and documented with the
  measurements. Verified under both OpenJDK 25.0.1 and GraalVM CE 25.0.2.
- Their macOS fixes (a skipped Shenandoah test on Apple Silicon, a `darwin` JNI include path) were
  independent evidence for the portability decisions; both are superseded by the portable versions.
- `FootprintEstimator` now accepts blank optional arguments, and `jvm-internals` has a
  `footprint-estimate` execution so its README command is one portable line.

## Decisions
All previously open decisions are settled and recorded in [ADR 0005](../docs/adr/0005-settled-decisions.md).
