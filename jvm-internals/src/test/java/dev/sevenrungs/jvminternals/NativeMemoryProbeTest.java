package dev.sevenrungs.jvminternals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.testkit.ForkedJvm;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class NativeMemoryProbeTest {

  @Test
  @Timeout(60)
  void definingClassesGrowsMetaspaceWhileTheyAreReachable() throws Exception {
    long before = NativeMemoryProbe.metaspaceUsedBytes();
    var keep = NativeMemoryProbe.defineHiddenClasses(1000);
    long after = NativeMemoryProbe.metaspaceUsedBytes();
    assertEquals(1000, keep.size());
    assertTrue(
        after > before,
        "metaspace must grow while 1000 classes are reachable: " + before + " -> " + after);
  }

  @Test
  @Timeout(60)
  void nmtIsOffByDefaultAndSaysSo() throws Exception {
    // Surefire's JVM is not started with -XX:NativeMemoryTracking, so the command reports it off.
    String summary = NativeMemoryProbe.nmtSummary();
    assertTrue(summary.contains("not enabled"), summary);
    assertEquals(-1, NativeMemoryProbe.committedKb(summary));
  }

  @Test
  @Timeout(90)
  void nmtReportsCommittedMemoryWhenTheChildJvmEnablesIt() throws Exception {
    var r =
        ForkedJvm.run(
            Duration.ofSeconds(60),
            "-XX:NativeMemoryTracking=summary",
            "-cp",
            System.getProperty("java.class.path"),
            "dev.sevenrungs.jvminternals.NativeMemoryProbe");
    assertEquals(0, r.exitCode(), r.output());
    String out = r.output();
    long committed =
        out.lines()
            .filter(l -> l.startsWith("NMT committed KB:"))
            .mapToLong(l -> Long.parseLong(l.substring("NMT committed KB:".length()).trim()))
            .findFirst()
            .orElseThrow();
    assertTrue(committed > 0, "NMT must report committed memory when enabled: " + out);
  }
}
