# Phase 3 — The Foreign Function & Memory API and native interop

JNI made native code a second language with its own build, its own bugs, and no safety. The FFM
API (JEP 454, final in JDK 22) moves the whole binding into Java: a native function is a
`MethodHandle`, native memory is a `MemorySegment`, and lifetime is an `Arena`. This phase is
about trusting that model enough to build real things on it, not just call `strlen`.

## Read in this order

1. [JEP 454](https://openjdk.org/jeps/454) in full. The sections on arenas, restricted methods and
   the "Memory access" ordering guarantees are the ones people skip and then get wrong.
2. The `MemoryLayout` javadoc: layout paths, `withTargetLayout`, sequence layouts and strides. Then
   `Linker.Option`: `captureCallState` (errno) and `firstVariadicArg`.
3. [JEP 472](https://openjdk.org/jeps/472), then find every JNI or `Unsafe` use in a codebase you
   know and decide which FFM construct replaces it.
4. The [jextract](https://github.com/openjdk/jextract) README and one generated binding, to see
   what a production-grade wrapper looks like before you write your own — see the note below on
   why this repository's own exercise doesn't use it.

## The three rungs

| Difficulty | Class | Run it |
|---|---|---|
| medium | `Strlen` | `mvn -q -pl native-interop compile exec:exec -Dexec.mainClass=dev.sevenrungs.nativeinterop.Strlen` |
| hard | `QsortStructs` | `mvn -q -pl native-interop compile exec:exec -Dexec.mainClass=dev.sevenrungs.nativeinterop.QsortStructs` |
| guru | `MappedRing` | see below — needs two terminals |

Every rung calls a restricted method (`Linker.downcallHandle`, `upcallStub`, or mapping a shared
segment), so `native-interop/pom.xml` wires `--enable-native-access=ALL-UNNAMED` into both the
exec arguments and Surefire — on this JDK (25.0.1) that flag silences a warning rather than fixing
an error, but JEP 472 promises the warning becomes an error later, and the rungs are written to
need the flag regardless.

**`MappedRing`** needs two real processes agreeing on a mapped file. Run these in two terminals
(Maven builds and forks a real `java` in each; the shell does not matter):

```
mvn -q -pl native-interop compile exec:exec -Dexec.mainClass=dev.sevenrungs.nativeinterop.MappedRing -Dexec.programArgs=produce
mvn -q -pl native-interop exec:exec -Dexec.mainClass=dev.sevenrungs.nativeinterop.MappedRing -Dexec.programArgs=consume
```

The consumer prints `500000500000` once both finish. Both default to `sevenrungs-ring.bin` in the
OS temp directory (`java.io.tmpdir`); pass `-Dring.path=<file>` to both if you want to run two
pairs at once.
`MappedRingTest` proves both the in-process protocol and the real two-process case (forking two
child JVMs via `ProcessBuilder`, the same pattern `jvm-internals`'s `GcMultiCollectorSmokeTest`
uses) as part of the normal `mvn verify` run.

## The exercise: bind a real library, then try to break it

> Bind a native library, then hand-write a small idiomatic Java API on top with arena-scoped
> resources and no leaked segments. Write tests that attempt use-after-close, out-of-bounds writes,
> and cross-thread access to a confined arena. Every one must fail as a Java exception, never a
> crash. Capture `errno` through `captureCallState` for one failing call and surface it as a typed
> exception.

What's here for it, under `exercise/`:

- **`CRuntime`** — an arena-scoped binding over three functions of the C runtime: `strtoll` (an
  out-pointer parameter, `char** endptr`, plus `errno`-based failure), `snprintf` (a *variadic*
  function, via `Linker.Option.firstVariadicArg`) and `memcpy`. One `Arena` per instance, closed
  once, frees every `MemorySegment` it ever allocated; an out-of-range number becomes
  `CRuntime.NativeCallException` carrying the real `errno` (`34` = `ERANGE`, captured with
  `captureCallState("errno")`) instead of a raw integer.
- The JMH half of this exercise lives in the sibling module,
  [`native-interop-bench`](../native-interop-bench/README.md), for the same reason
  `concurrency-jmm-jcstress` is its own module: it needs an annotation processor and its own shaded
  jar.

**Why the C runtime and not zlib or libsodium — a decision made for portability.** An earlier
version of this exercise bound zlib by the file name `libz.so.1`. That name exists on Linux only:
on Windows the binding failed with `Cannot open library: libz.so.1`, and macOS names it
`libz.dylib`. No third-party native library is installed on every OS, and compiling one needs a C
toolchain, so the only native code every machine with a JDK is guaranteed to have is the C runtime
itself (glibc/musl on Linux, libSystem on macOS, the Universal CRT on Windows), reached through
`Linker.nativeLinker().defaultLookup()`. Every lesson the zlib version taught survives: layouts,
downcalls, out-pointers, variadics, `errno`, arena lifetime. What is lost is binding a *third-party*
library and a live JNI-vs-FFM comparison; the earlier measured result is kept, as history, in the
bench module's README.

**`size_t` is not `long`.** `Strlen`, `QsortStructs`, `CRuntime` and the bench ask the linker for
`size_t` via `Linker.nativeLinker().canonicalLayouts()` instead of hard-coding `JAVA_LONG`. C's
`long` is 4 bytes on 64-bit Windows (LLP64) and 8 on 64-bit Linux/macOS (LP64); `size_t` follows the
platform ABI either way.

**Why hand-written bindings, not jextract**: `jextract` is a separate LLVM-based release artifact,
not a Maven dependency. `Strlen` and `QsortStructs` above already hand-write their
`FunctionDescriptor`/`MethodHandle` bindings directly rather than through generated code, so
`CRuntime` does the same — a deliberate, documented substitution rather than silently skipping the
step or claiming a tool ran that didn't.

**Safety tests, proven, not asserted**: `CRuntimeTest` closes a binding and then touches a segment
it handed out (`IllegalStateException`), writes one byte past a scratch segment's end
(`IndexOutOfBoundsException`), and touches a confined arena's segment from a different thread
(`java.lang.WrongThreadException` — it lives in `java.lang`, not `java.lang.foreign`, easy to
guess wrong). Every one is a real Java exception a real test provokes, never a crash.
