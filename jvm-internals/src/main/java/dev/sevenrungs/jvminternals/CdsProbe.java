package dev.sevenrungs.jvminternals;

// Class-Data Sharing (CDS / AppCDS): startup time is largely spent loading, parsing, verifying and
// linking classes. CDS stores the parsed, verified form in a memory-mappable archive so a later JVM
// maps it instead of redoing the work. The JDK ships an archive for its own classes (the default
// CDS archive); a *dynamic* archive adds the application's classes on top:
//
//   java -XX:ArchiveClassesAtExit=app.jsa -cp app.jar Main     # run once, archive at exit
//   java -XX:SharedArchiveFile=app.jsa    -cp app.jar Main     # later runs map the archive
//
// Two facts worth knowing, both observed by CdsProbeTest rather than assumed:
//  1. Only classes from a JAR are archived. Classes on a plain directory classpath are skipped with
//     "Skipping <class>: Unsupported location" - the most common reason "I enabled AppCDS and
//     nothing happened".
//  2. The class-load log tells you whether it worked: "source: shared objects file (top)" for a
// class
//     served from the dynamic archive, versus "source: file:/..." or "jrt:/..." when it was loaded
//     the slow way.
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class CdsProbe {

  private CdsProbe() {}

  /** Does a little work with a few JDK and application classes so there is something to archive. */
  public static void main(String[] args) {
    Map<Boolean, List<Integer>> parts =
        java.util.stream.IntStream.rangeClosed(1, 20)
            .boxed()
            .collect(Collectors.partitioningBy(i -> i % 2 == 0));
    System.out.println("cds-probe ok " + parts.get(true).size() + "/" + parts.get(false).size());
  }
}
