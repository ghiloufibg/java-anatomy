package dev.sevenrungs.jvminternals;

// Where JVM memory goes besides the Java heap. Two views, both portable:
//  - the "Metaspace" memory pool (class metadata), read from the standard MemoryPoolMXBean API;
//  - Native Memory Tracking (NMT), HotSpot's own accounting of its native allocations, enabled with
//    -XX:NativeMemoryTracking=summary and read through the DiagnosticCommand MBean (the same data
//    `jcmd <pid> VM.native_memory` prints), so no external tool and no OS-specific command is
// needed.
import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.invoke.MethodHandles;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryPoolMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.management.ObjectName;

public final class NativeMemoryProbe {

  private static final Pattern TOTAL =
      Pattern.compile("Total: reserved=(\\d+)KB, committed=(\\d+)KB");

  private NativeMemoryProbe() {}

  /** Bytes currently used in the Metaspace pool. */
  public static long metaspaceUsedBytes() {
    for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
      if (pool.getName().equals("Metaspace")) return pool.getUsage().getUsed();
    }
    throw new IllegalStateException("no Metaspace memory pool: not a HotSpot-style JVM?");
  }

  /**
   * Defines {@code count} tiny hidden classes (JEP 371) and returns them so the caller keeps them
   * reachable: class metadata is only reclaimed once its class (here, its loader) is unreachable.
   */
  public static List<Class<?>> defineHiddenClasses(int count) throws Exception {
    byte[] bytes =
        ClassFile.of()
            .build(
                ClassDesc.of(NativeMemoryProbe.class.getPackageName(), "Gen"),
                cb -> cb.withFlags(ClassFile.ACC_PUBLIC | ClassFile.ACC_FINAL));
    List<Class<?>> classes = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      classes.add(MethodHandles.lookup().defineHiddenClass(bytes, false).lookupClass());
    }
    return classes;
  }

  /** NMT's summary text, or its "not enabled" message when the JVM was started without it. */
  public static String nmtSummary() throws Exception {
    Object result =
        ManagementFactory.getPlatformMBeanServer()
            .invoke(
                new ObjectName("com.sun.management:type=DiagnosticCommand"),
                "vmNativeMemory",
                new Object[] {new String[] {"summary"}},
                new String[] {String[].class.getName()});
    return String.valueOf(result);
  }

  /** Committed native memory in KB from an NMT summary, or -1 if the text has no total. */
  public static long committedKb(String summary) {
    Matcher m = TOTAL.matcher(summary);
    return m.find() ? Long.parseLong(m.group(2)) : -1;
  }

  public static void main(String[] args) throws Exception {
    long before = metaspaceUsedBytes();
    List<Class<?>> keep = defineHiddenClasses(2000);
    long after = metaspaceUsedBytes();
    System.out.println(
        "metaspace used: "
            + before
            + " -> "
            + after
            + " bytes after "
            + keep.size()
            + " hidden classes");
    String summary = nmtSummary();
    System.out.println("NMT committed KB: " + committedKb(summary));
    System.out.println(summary.lines().limit(3).reduce("", (a, b) -> a + b + "\n"));
  }
}
