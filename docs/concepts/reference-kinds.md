# Reference strengths, queues and Cleaner

**Phase:** 2 · **Runnable:** [`ReferenceKinds`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/ReferenceKinds.java)

1. **Mental model** — a reference's *strength* says what the collector may do to its referent:
   strong (never), soft (only under memory pressure), weak (at the next collection that finds it
   unreachable), phantom (it is already gone; the reference only announces that).
2. **Where it lives** — `java.lang.ref` package documentation (reachability levels);
   `java.lang.ref.Cleaner` (JDK 9) is the supported replacement for `finalize()`.
3. **Observe it** — `mvn -q -pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.ReferenceKinds`.
4. **Break it** — hold the object strongly and the weak reference survives every `System.gc()`;
   drop the last strong reference and it is cleared and enqueued; a `PhantomReference.get()` is
   `null` always. Capture the registered object inside a `Cleaner` action and it never runs, because
   the action itself keeps the object reachable.
5. **Version notes** — `finalize()` is deprecated for removal; `Cleaner` runs actions on its own
   thread.
6. **Pitfalls** — `System.gc()` is a request, not a guarantee, so tests poll (bounded) for the
   observable outcome instead of sleeping a fixed time. Soft references are deliberately untested:
   when they clear depends on a heap-pressure policy, not on reachability alone.
7. **Portability** — behaviour is specified by reachability, not by OS; only *timing* varies, which
   is why every wait is a bounded poll.
