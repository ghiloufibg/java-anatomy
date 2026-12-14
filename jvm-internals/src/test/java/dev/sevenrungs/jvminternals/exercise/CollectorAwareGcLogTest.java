package dev.sevenrungs.jvminternals.exercise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.jvminternals.exercise.CollectorAwareGcLog.Collector;
import dev.sevenrungs.testkit.ForkedJvm;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class CollectorAwareGcLogTest {

  // Lines copied verbatim from real logs captured on JDK 25.0.1 (-Xlog:gc*).
  private static final List<String> SERIAL =
      List.of(
          "[0.021s][info][gc     ] Using Serial",
          "[0.066s][info][gc,start    ] GC(0) Pause Young (Allocation Failure)",
          "[0.068s][info][gc          ] GC(0) Pause Young (Allocation Failure) 9M->2M(30M) 2.183ms",
          "[0.137s][info][gc             ] GC(18) Pause Full (Allocation Failure) 28M->6M(30M) 9.630ms");
  private static final List<String> PARALLEL =
      List.of(
          "[0.012s][info][gc     ] Using Parallel",
          "[0.060s][info][gc          ] GC(0) Pause Young (Allocation Failure) 9M->2M(31M) 1.351ms");
  private static final List<String> ZGC =
      List.of(
          "[0.021s][info][gc     ] Using The Z Garbage Collector",
          "[0.106s][info][gc          ] GC(0) Major Collection (Warmup)",
          "[0.106s][info][gc,phases   ] GC(0) Y: Pause Mark Start (Major) 0.012ms",
          "[0.108s][info][gc,phases   ] GC(0) Y: Pause Mark End 0.013ms",
          "[0.111s][info][gc,phases   ] GC(0) O: Pause Mark End 0.017ms",
          "[0.113s][info][gc          ] GC(0) Major Collection (Warmup) 4M(12%)->14M(44%) 0.007s");
  // Shenandoah: the one line quoted in the module README from an earlier capture on another JVM.
  private static final List<String> SHENANDOAH =
      List.of(
          "[0.050s][info][gc] Using Shenandoah",
          "[0.100s][info][gc] GC(0) Pause Init Mark (unload classes) 0.087ms");

  @Test
  void detectsEveryCollectorFromItsUsingLine() {
    assertEquals(Collector.SERIAL, CollectorAwareGcLog.detect(SERIAL));
    assertEquals(Collector.PARALLEL, CollectorAwareGcLog.detect(PARALLEL));
    assertEquals(Collector.ZGC, CollectorAwareGcLog.detect(ZGC));
    assertEquals(Collector.SHENANDOAH, CollectorAwareGcLog.detect(SHENANDOAH));
    assertEquals(Collector.G1, CollectorAwareGcLog.detect(List.of("[0.01s][info][gc] Using G1")));
    assertEquals(Collector.UNKNOWN, CollectorAwareGcLog.detect(List.of("nothing here")));
  }

  @Test
  void serialAndParallelUseG1sGrammarAndPairStartLinesWithTimedEndLines() {
    var s = CollectorAwareGcLog.summarize(SERIAL);
    assertEquals(2, s.pauses().size(), "the bare start line must not count as a pause");
    assertEquals(2.183, s.pauses().get(0).durationMillis(), 1e-9);
    assertEquals(9.630, s.maxPauseMillis(), 1e-9);
    assertEquals(1, CollectorAwareGcLog.summarize(PARALLEL).pauses().size());
  }

  @Test
  void zgcPausesAreOneLinePerPhaseAndTheSecondsSummaryIsNotAPause() {
    var s = CollectorAwareGcLog.summarize(ZGC);
    assertEquals(3, s.pauses().size());
    assertEquals(
        List.of("Mark Start (Major)", "Mark End", "Mark End"),
        s.pauses().stream().map(CollectorAwareGcLog.Pause::detail).toList());
    assertEquals(0.012 + 0.013 + 0.017, s.totalPauseMillis(), 1e-9);
  }

  @Test
  void shenandoahPauseHasNoStartLine() {
    var s = CollectorAwareGcLog.summarize(SHENANDOAH);
    assertEquals(1, s.pauses().size());
    assertEquals("Init Mark (unload classes)", s.pauses().get(0).detail());
  }

  /** Real runs: Serial, Parallel and ZGC exist in every HotSpot build, so none can be skipped. */
  @Test
  @Timeout(120)
  void liveRunsOfEachUniversalCollectorAreDetectedAndParsed() throws Exception {
    for (var entry :
        List.of(
            new String[] {"-XX:+UseSerialGC", "SERIAL"},
            new String[] {"-XX:+UseParallelGC", "PARALLEL"},
            new String[] {"-XX:+UseZGC", "ZGC"})) {
      List<String> lines = runWorkload(entry[0]);
      var summary = CollectorAwareGcLog.summarize(lines);
      assertEquals(Collector.valueOf(entry[1]), summary.collector(), entry[0]);
      assertFalse(summary.pauses().isEmpty(), "no pauses parsed for " + entry[0]);
      assertTrue(summary.pauses().stream().allMatch(p -> p.durationMillis() >= 0));
    }
  }

  private static List<String> runWorkload(String gcFlag) throws IOException, InterruptedException {
    Path log = Files.createTempFile("gc-aware-", ".log");
    Path crash = Files.createTempFile("gc-aware-crash-", ".log");
    try {
      var r =
          ForkedJvm.run(
              Duration.ofSeconds(60),
              "-Xmx32m",
              gcFlag,
              "-XX:ErrorFile=" + crash,
              "-Xlog:gc*:file=" + log,
              "-cp",
              System.getProperty("java.class.path"),
              "dev.sevenrungs.jvminternals.exercise.AllocationWorkload",
              "800000");
      assertEquals(0, r.exitCode(), gcFlag + ": " + r.output());
      return Files.readAllLines(log);
    } finally {
      Files.deleteIfExists(log);
      Files.deleteIfExists(crash);
    }
  }
}
