# Class-Data Sharing (CDS / AppCDS)

**Phase:** 2 · **Runnable:** [`CdsProbe`](../../jvm-internals/src/main/java/dev/sevenrungs/jvminternals/CdsProbe.java) (driven by `CdsProbeTest`)

1. **Mental model** — startup is largely spent loading, parsing, verifying and linking classes. CDS
   stores the already-parsed, already-verified form in an archive the next JVM memory-maps instead.
   The JDK ships an archive for its own classes; a *dynamic* archive adds your application's.
2. **Where it lives** — `-XX:ArchiveClassesAtExit=<file>` (create), `-XX:SharedArchiveFile=<file>`
   (use). Which classes a run served from the archive is visible with `-Xlog:class+load`: a class
   says `source: shared objects file (top)` when it came from the dynamic archive.
3. **Observe it** — `mvn -q -pl jvm-internals test -Dtest=CdsProbeTest`. The test builds a jar from
   the module's classes (with `java.util.jar`), runs a child JVM to create the archive, runs another
   with it, and reads the class-load log for the application class.
4. **Break it** — the finding that matters: classes loaded from a **plain directory** classpath are
   *not archived*. Creating an archive from `target/classes` prints
   `Skipping dev/sevenrungs/...: Unsupported location`, and the later run loads the class the slow
   way. `CdsProbeTest` proves both halves: jar → served from the archive; directory → not. This is
   the usual reason "I enabled AppCDS and nothing changed".
5. **Version notes** — dynamic archiving at exit arrived in JDK 13 (JEP 350); JDK 19 added
   `-XX:+AutoCreateSharedArchive`. Check the current JEP index before relying on version numbers: this
   repo did not verify them.
6. **Pitfalls** — an archive is tied to the exact JVM build and the classpath it was made with
   (jar paths and modification times are validated); copy it to another JVM or edit the jar and it
   is silently ignored. No startup *timing* is claimed here: measuring it needs many runs on a quiet
   machine.
7. **Portability** — flags and log text are identical on every OS; the archive file is not portable
   between machines, which is why the test creates its own in a temp directory and deletes it.
