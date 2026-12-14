# Watching the JIT with JFR events

**Phase:** 2 · **Runnable:** [`JitWatch`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/JitWatch.java)

1. **Mental model** — HotSpot starts every method in the interpreter, counts invocations and loop
   back-edges, and promotes hot ones through compiler tiers: 0 interpreter, 1–3 C1 (3 = with full
   profiling), 4 = the optimizing compiler. A loop already running is compiled in place (OSR).
2. **Where it lives** — `src/hotspot/share/compiler/compilationPolicy.cpp` (thresholds and tier
   transitions); JFR events `jdk.Compilation` and `jdk.Deoptimization`.
3. **Observe it** — `mvn -q -pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.JitWatch`.
   Sample output from the machine this was written on (Windows x64, GraalVM CE 25.0.2):
   ```
   compile #1290  level 3  OSR     compiler=c1
   compile #1291  level 3  normal  compiler=c1
   compile #1292  level 4  OSR     compiler=jvmci
   compile #1301  level 4  normal  compiler=jvmci
   deoptimizations: 0
   ```
   The method was first compiled by C1 with profiling (twice: once for the running loop, once for
   calls), then by the top tier, here the Graal compiler (`jvmci`), not C2.
4. **Break it** — flags change the picture; each of these was run on this machine:

   | Flags | What `JitWatch` reported |
   |---|---|
   | `-Xint` | 0 compilations — the interpreter only, as expected |
   | `-XX:TieredStopAtLevel=1` | level 1 only, by `c1` (OSR + normal) — the climb stops at C1 |
   | `-XX:-TieredCompilation` | level 4 directly, by **`c2`** (OSR + normal), no C1 stage |
   | (default, this GraalVM) | C1 level 3, then level 4 by `jvmci` |

   So on GraalVM the top tier is Graal only while tiered compilation drives it; turn tiering off
   and HotSpot's own C2 compiles instead. Compare with `-XX:+PrintCompilation`, which prints the
   same facts as untyped text.
5. **Version notes** — the event's success field is spelled `succeded` in the JFR metadata (sic);
   look fields up with `jfr`/`EventType.getFields()` rather than guessing.
6. **Pitfalls** — a timing demo is not a specification: the tiers visited, their order and their
   speed vary with JVM build, CPU count and load. `JitWatch` waits on the *event*, not a sleep, and
   its test asserts only that a compilation was recorded and that its tier is 1–4.
7. **Portability** — JFR is part of the JDK on every OS. What differs per JVM build is the
   *compiler* behind level 4 (C2 on most builds, Graal on GraalVM); the field `compiler` says which.
