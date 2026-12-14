package dev.sevenrungs.productionjvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Production diagnostics, all driven through JDK APIs so they behave identically on every OS. */
class DiagnosticsTest {

  @Test
  @Timeout(60)
  void threadMxBeanFindsAMonitorDeadlockAndNamesBothThreads() throws Exception {
    var scenario = DeadlockDiagnostics.startDeadlock("dd");
    List<String> names = List.of();
    long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
    while (names.size() < 2 && System.nanoTime() < deadline) {
      Thread.sleep(50);
      names = DeadlockDiagnostics.deadlockedThreadNames();
    }
    assertTrue(names.contains(scenario.firstThreadName()), names.toString());
    assertTrue(names.contains(scenario.secondThreadName()), names.toString());
    String report = DeadlockDiagnostics.describeDeadlock();
    assertTrue(report.contains("held by"), report);
  }

  @Test
  @Timeout(60)
  void classHistogramShowsALeakGrowingAndShrinkingAfterTheFix() throws Exception {
    String leaked = LeakDiagnostics.Leaked.class.getName();
    LeakDiagnostics.leak(5_000);
    long leaking = LeakDiagnostics.liveInstances(leaked);
    assertTrue(leaking >= 5_000, "the registry keeps every instance reachable: " + leaking);

    LeakDiagnostics.fix();
    long fixed = LeakDiagnostics.liveInstances(leaked); // the command runs a full GC first
    assertTrue(fixed < leaking, "after the fix the instances are collectable: " + fixed);
  }

  @Test
  @Timeout(60)
  void heapDumpIsAnHprofFile() throws Exception {
    LeakDiagnostics.leak(100);
    Path dir = Files.createTempDirectory("heapdump-");
    Path file = dir.resolve("dump.hprof"); // dumpHeap refuses to overwrite, so name a new file
    try {
      LeakDiagnostics.heapDump(file);
      assertTrue(Files.size(file) > 0);
      assertTrue(
          LeakDiagnostics.hprofHeader(file).startsWith("JAVA PROFILE 1.0"),
          LeakDiagnostics.hprofHeader(file));
    } finally {
      LeakDiagnostics.fix();
      Files.deleteIfExists(file);
      Files.deleteIfExists(dir);
    }
  }

  @Test
  @Timeout(120)
  void ourOwnHprofReaderConfirmsTheLeakFromTheDumpAlone() throws Exception {
    LeakDiagnostics.leak(2_000);
    Path dir = Files.createTempDirectory("hprof-read-");
    Path file = dir.resolve("dump.hprof");
    try {
      LeakDiagnostics.heapDump(file);
      var summary = HprofReader.read(file);
      assertTrue(summary.header().startsWith("JAVA PROFILE 1.0"), summary.header());
      assertTrue(summary.idSize() == 4 || summary.idSize() == 8, "id size: " + summary.idSize());
      assertTrue(
          summary.instancesOf(LeakDiagnostics.Leaked.class.getName()) >= 2_000,
          "the dump must contain the leaked instances: "
              + summary.instancesOf(LeakDiagnostics.Leaked.class.getName()));
      assertTrue(
          summary.instancesOf("java.lang.String") > 0, "every JVM has live Strings in its heap");
      assertTrue(
          summary.byClass().get("byte[]").instances() > 0, "byte[] arrays (backing Strings)");
    } finally {
      LeakDiagnostics.fix();
      Files.deleteIfExists(file);
      Files.deleteIfExists(dir);
    }
  }

  @Test
  @Timeout(60)
  void anExplicitGcNeedsASafepointAndJfrReportsIt() throws Exception {
    var seen = SafepointWatch.observeDuringGc(Duration.ofSeconds(30));
    assertFalse(seen.isEmpty(), "System.gc() cannot run without a safepoint");
    for (var sp : seen) {
      assertTrue(sp.durationNanos() >= 0 && sp.totalThreads() > 0, sp.toString());
    }
  }

  @Test
  @Timeout(120)
  void attachReadsAnotherRunningJvmByPidIncludingOverJmx() throws Exception {
    Process child = AttachDiagnostics.startIdleChild("diag-marker-42");
    try {
      var facts = AttachDiagnostics.inspect(child.pid());
      assertEquals("diag-marker-42", facts.markerProperty());
      assertEquals(System.getProperty("java.version"), facts.javaVersion());
      assertTrue(
          facts.inputArguments().contains("-Dmarker=diag-marker-42"),
          "JMX proxy must report the child's own launch flags: " + facts.inputArguments());
    } finally {
      child.destroyForcibly();
      child.waitFor();
    }
  }
}
