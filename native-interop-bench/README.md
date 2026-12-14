# Phase 3 exercise (JMH half) — the cost of the Java/native boundary

Three ways to copy a Java `byte[]` with the C runtime's `memcpy` (a function every OS's C runtime
has, reached through `Linker.defaultLookup()`), differing only in how the bytes reach native code:

| Benchmark | How it gets the bytes to native code |
|---|---|
| `offHeapCopyInCopyOut` | Allocates off-heap `MemorySegment`s, copies the array in, calls `memcpy`, copies the result back out |
| `criticalHeapZeroCopy` | `Linker.Option.critical(true)`: the downcall takes the **heap** arrays directly (`MemorySegment.ofArray`), so there is no copy in or out |
| `pureJavaArrayCopy` | `System.arraycopy`, the pure-Java baseline for the same job |

Everything here is pure Java plus the C runtime — no JNI, no C source, no compiler toolchain — so
it builds and runs the same way on Windows, macOS and Linux.

Run it for real (a short profile — the default warmup/measurement takes several minutes):

```
mvn -q -pl native-interop-bench -am package -DskipTests
java -jar native-interop-bench/target/benchmarks.jar -f 1 -wi 2 -i 2 -r 1
```

**Only compare the three rows to each other, within one run on one machine.** Absolute numbers
depend on the CPU, the JVM build and the OS, which is why none are hard-coded into tests. A very
short profile (3 measured one-second iterations on the Windows x64 machine this was ported on)
produced error bars wider than the differences between the three paths, so it supports no ordering
claim; use the defaults (or more iterations) before drawing one.

## A correction: `Linker.Option.critical` does exist on JDK 25

An earlier version of this README claimed `Linker.Option.critical(boolean allowHeapAccess)` "does
not exist on this JDK", based on a `javap` listing of `Linker$Option` that showed `isTrivial()`
instead. Re-checked on JDK 25.0.1 for this rewrite:

```
public static java.lang.foreign.Linker$Option critical(boolean);
```

So the earlier plan's premise was right and the correction was wrong: FFM *does* have a
zero-copy path for heap arrays, and `criticalHeapZeroCopy` above uses it. (The claim's source —
`isTrivial()` — was the earlier name of this option in older JDKs.) What `critical(true)` buys, and
what it costs: the JVM does not transition the thread state around the call, so the call must be
short and must not call back into Java; in exchange, heap segments are legal arguments.

## History: what the earlier zlib/JNI version measured

Recorded, not reproducible any more: the previous version of this module compared an FFM zlib
wrapper against two JNI paths (`GetPrimitiveArrayCritical` and `GetByteArrayElements`) calling
zlib's `compress2`, on x86-64 Linux, 2026-09-14. It was removed because it required `gcc`, zlib
headers and a Linux-only `.so`, which cannot be present on every machine.

```
ZlibBenchmarks.ffmZlibCodec          4096  avgt  2   57.182  us/op
ZlibBenchmarks.ffmZlibCodec         65536  avgt  2  817.693  us/op
ZlibBenchmarks.jniCopying            4096  avgt  2   14.429  us/op
ZlibBenchmarks.jniCopying           65536  avgt  2  203.423  us/op
ZlibBenchmarks.jniCriticalZeroCopy   4096  avgt  2   14.280  us/op
ZlibBenchmarks.jniCriticalZeroCopy  65536  avgt  2  206.403  us/op
```

Its two findings, kept as observations from that run only: the two JNI paths were statistically
indistinguishable, and the FFM wrapper was ~4x slower — because it allocated three fresh native
segments per call and copied the payload in and out, which is exactly the cost the
`critical(true)` path here is meant to expose.

## The smoke test vs. the real benchmark

`BoundaryCopiersTest` (part of the normal `mvn verify` run) checks all three paths produce
byte-identical results, including empty input, and that the zero-copy path does not alias its
source. It does not go through the JMH harness at all, for the same reason
`concurrency-jmm-jcstress` doesn't run a real jcstress suite during `verify`: a real benchmark run
takes minutes (a JVM fork per method x parameter combination) and doesn't belong in the build.
