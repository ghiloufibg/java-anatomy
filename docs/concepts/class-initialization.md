# Class initialization and its deadlock

**Phase:** 2 · **Runnable:** [`ClassInitProbe`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/ClassInitProbe.java)

1. **Mental model** — a class is *initialized* (its `<clinit>` runs) once, on the first of a short
   list of triggers, under a per-class lock. Everything else — loading, linking, naming it — leaves
   it uninitialized.
2. **Where it lives** — JLS §12.4.1 (triggers), JVMS §5.5 (initialization procedure and its lock).
3. **Observe it** — `mvn -q -pl jvm-internals compile exec:exec -Dexec.mainClass=dev.sevenrungs.jvminternals.ClassInitProbe`:
   ```
   after reading two constants: []
   after reading a non-constant static: [Base.<clinit>, Derived.<clinit>, Derived.compute]
   init deadlock: X thread alive=true, Y thread alive=true
   ThreadMXBean.findDeadlockedThreads() sees it: false
   ```
4. **Break it** — two classes whose static initializers each need the other, started from two
   threads, deadlock; latches inside the initializers force the interleaving, so it is certain.
   The threads cannot be interrupted out, so they are daemons.
5. **Version notes** — unchanged in substance since the original JVMS.
6. **Pitfalls** — reading a `static final` compile-time constant does not initialize the class (javac
   inlines it). The superclass always initializes first. And the finding worth remembering:
   **`ThreadMXBean.findDeadlockedThreads()` does not report a class-initialization deadlock**
   (measured: `false` while both threads were stuck), because the JVM's init lock is not a Java
   monitor. A jstack-style deadlock report can therefore be empty during a real hang; look for
   threads blocked in `<clinit>` frames instead.
7. **Portability** — pure JVM behaviour, identical everywhere. The ordering test is one method on
   purpose: a class initializes once per JVM, so the observable order exists only for the first touch.
