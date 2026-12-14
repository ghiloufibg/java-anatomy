# Reading a GC log: one question, four grammars

**Phase:** 2 · **Runnable:** [`CollectorAwareGcLog`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/CollectorAwareGcLog.java) (G1 detail: [`GcLogParser`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/exercise/GcLogParser.java))

1. **Mental model** — "how long was the application stopped, and why?" is answerable from any
   collector's log, but each writes it differently. A parser written against one silently
   mis-reads the others.
2. **Where it lives** — unified logging, `-Xlog:gc*`; the first line names the collector
   (`Using Serial`, `Using Parallel`, `Using G1`, `Using The Z Garbage Collector`, `Using Shenandoah`).
3. **Observe it** — `mvn -q -pl jvm-internals test -Dtest=CollectorAwareGcLogTest`, which also
   runs real Serial, Parallel and ZGC workloads in child JVMs. Real lines from this JDK:

   | Collector | Pause line |
   |---|---|
   | Serial, Parallel (G1 is the same shape) | `GC(0) Pause Young (Allocation Failure) 9M->2M(30M) 2.183ms` — preceded by a bare start line |
   | Generational ZGC | `GC(0) Y: Pause Mark Start (Major) 0.012ms` — one line per phase, tagged `Y:`/`O:`; the collection summary is a *separate* line in **seconds** with percentages |
   | Shenandoah | `GC(0) Pause Init Mark (unload classes) 0.087ms` — no start line |

4. **Break it** — feed a ZGC log to the G1 parser and it finds no pauses; feed it the ZGC summary
   line (`… 0.007s`) and a naive "duration" regex reports a 7-second pause that was 7 ms.
5. **Version notes** — Serial/Parallel/G1 share the pause shape; ZGC became generational by
   default in JDK 23 (JEP 474) and tags its phases with the generation.
6. **Pitfalls** — Shenandoah is covered by a recorded line, not a live run: this JVM build cannot
   run it (GraalVM's Graal compiler rejects it). Serial, Parallel and ZGC exist in every HotSpot
   build, so those live runs are never skipped.
7. **Portability** — log text is the same on every OS; only the JVM *build* decides which collectors
   exist.
