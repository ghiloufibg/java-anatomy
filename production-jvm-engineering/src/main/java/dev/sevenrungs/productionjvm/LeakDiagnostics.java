package dev.sevenrungs.productionjvm;

// Diagnosing a memory leak with only what ships in the JDK: the class histogram (the data behind
// `jcmd <pid> GC.class_histogram`) and a heap dump (`jcmd <pid> GC.heap_dump`), both reachable
// in-process through MBeans, so the same code runs on every OS.
//
// The classic leak: a static collection that listeners/caches are added to and never removed from.
// A histogram taken twice shows one class's instance count only going up; a heap dump then lets you
// ask "what holds them?" in a tool such as Eclipse MAT or VisualVM.
import com.sun.management.HotSpotDiagnosticMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.management.ObjectName;

public final class LeakDiagnostics {

  /** A payload whose live count the histogram reports. */
  public static final class Leaked {
    final byte[] payload = new byte[256];
  }

  /** The leak: a static registry nothing ever removes from. */
  private static final List<Leaked> REGISTRY = new ArrayList<>();

  private LeakDiagnostics() {}

  public static void leak(int instances) {
    for (int i = 0; i < instances; i++) REGISTRY.add(new Leaked());
  }

  public static void fix() {
    REGISTRY.clear();
  }

  /**
   * Live instance count of {@code className} per the class histogram. The diagnostic command
   * performs a full GC first, so the count is of live (reachable) instances only.
   */
  public static long liveInstances(String className) throws Exception {
    Object histogram =
        ManagementFactory.getPlatformMBeanServer()
            .invoke(
                new ObjectName("com.sun.management:type=DiagnosticCommand"),
                "gcClassHistogram",
                new Object[] {new String[0]},
                new String[] {String[].class.getName()});
    for (String line : String.valueOf(histogram).split("\\R")) {
      // "   3:        100          25600  dev.sevenrungs...LeakDiagnostics$Leaked"
      String[] cols = line.trim().split("\\s+");
      if (cols.length >= 4 && cols[cols.length - 1].equals(className)) {
        return Long.parseLong(cols[cols.length - 3]);
      }
    }
    return 0;
  }

  /** Writes a live-objects HPROF heap dump to {@code file} (which must not already exist). */
  public static void heapDump(Path file) throws IOException {
    ManagementFactory.getPlatformMXBean(HotSpotDiagnosticMXBean.class)
        .dumpHeap(file.toString(), true);
  }

  /** The 18-byte magic every HPROF file starts with, e.g. {@code JAVA PROFILE 1.0.2}. */
  public static String hprofHeader(Path file) throws IOException {
    byte[] head = new byte[18];
    try (var in = Files.newInputStream(file)) {
      int n = in.readNBytes(head, 0, head.length);
      return new String(head, 0, n, StandardCharsets.US_ASCII);
    }
  }
}
