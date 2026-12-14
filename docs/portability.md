# Portability: what "runs on every OS" means

**Requirement.** A machine with only JDK 25 (and the bundled `mvnw`) can run `./mvnw verify` to
green with **zero failed and zero skipped tests**, and every documented command works as written in
any shell.

**Rule.** Code may *observe* the host (print it) but may never *branch on it or require it*.

## What is banned, and why

| Banned | Why it breaks | Instead |
|---|---|---|
| OS path literals (`/tmp`, `/dev/shm`, `/proc`, `/sys`) | do not exist on Windows | `Files.createTempFile`, `java.io.tmpdir`, `target/` |
| native-library file names (`libz.so.1`, `.dll`, `.dylib`) | one name per OS; the library may not be installed | the C runtime via `Linker.defaultLookup()` |
| `sh`, `bash`, `cmd`, `gcc`, `-lz` | need a shell or C toolchain | pure Java, `mvn` goals |
| `java` resolved from `PATH` | can be a different JDK than the one running Maven | `${java.home}/bin/java` |
| `assumeTrue`, `@Disabled`, `@EnabledOnOs` … | a skipped test is a green build that proved nothing | make the test portable, or assert both outcomes |
| `printf`/`String.format` without a `Locale` | `1.5` becomes `1,5` in many locales | `Locale.ROOT` |
| `new String(bytes)`, `getBytes()`, readers without a charset | default charset differs by OS/locale | `StandardCharsets.UTF_8` |
| POSIX-only commands in READMEs (`$(…)`, `\` continuations, `export`) | do not work in PowerShell/cmd | named `mvn exec:exec@id` runs |

## How it is enforced

The first module in the reactor, `build-guards`, runs `PlatformScan` over every other module's
sources, poms and READMEs, and fails `verify` on any hit. `PlatformScanTest` proves each rule fires
and that portable code is left alone, so a green scan means something. A line that truly needs an
exception carries `platform-ok: <reason>`; there is currently one.

`maven-enforcer` requires JDK 25+ and Maven 3.9+. `.gitattributes` pins line endings to LF.

## What differs between machines anyway — and how that is handled

| Varies with | Example | Handling |
|---|---|---|
| JVM **build** (not OS) | Shenandoah missing, or refused under GraalVM's Graal JIT | detect by running it; assert *both* outcomes ([`GcMultiCollectorSmokeTest`](../jvm-internals/src/test/java/dev/sevenrungs/jvminternals/exercise/GcMultiCollectorSmokeTest.java)) |
| JVM **build**: JVMCI (GraalVM) | the JEP 483 AOT cache serves 99.2% of classes on OpenJDK 25.0.1 but 93.1% on GraalVM CE 25.0.2; a *measured* live heap includes Graal's own data, so heap-vs-JOL checks drift | strict thresholds stay where they were measured to hold; on a build whose `java.vm.version` contains `jvmci` the AOT floor is 0.90 and the heap-measured tolerances widen, while the exact (JOL) claims stay strict ([`StartupComparisonTest`](../production-jvm-engineering/src/test/java/dev/sevenrungs/productionjvm/startup/StartupComparisonTest.java), [`FootprintComparisonTest`](../jvm-internals/src/test/java/dev/sevenrungs/jvminternals/footprint/FootprintComparisonTest.java)); both JDKs are run |
| CPU / memory | default heap = ¼ of RAM; core count | pin with flags (`-Xmx`, `ContainerProfile`) |
| Hardware memory model, JIT timing, SIMD width | store-buffering reorderings, allocation trends | print, never assert; assert only what the JLS/JVMS guarantees |
| Kernel features | CFS throttling, cgroups | not reproduced; kept as recorded evidence plus a parser ([`CpuStatParser`](../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/CpuStatParser.java)) |
| Third-party native libraries | zlib | not used; the C runtime is the only native code every OS has |

## What was given up, honestly

Live CFS throttling, binding a *third-party* native library, and a live JNI-vs-FFM comparison are no
longer runnable code. See [ADR 0001](adr/0001-one-portable-tier.md).

## Verification status

Verified: Windows x64, JDK 25 (GraalVM CE 25.0.2 running Maven). **Not yet run** on Linux, macOS or
arm64: the replacements use only JDK APIs and C-runtime symbols, so they are expected to work, but
there is no CI. Run `./mvnw verify` on those machines and treat a failure as a bug in this repo.
