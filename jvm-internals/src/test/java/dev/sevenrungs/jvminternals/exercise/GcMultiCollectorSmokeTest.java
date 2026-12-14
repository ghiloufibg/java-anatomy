package dev.sevenrungs.jvminternals.exercise;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.testkit.ForkedJvm;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Forks {@link AllocationWorkload} as a real child JVM under each of the three collectors this JDK
 * ships (confirmed present via {@code -XX:+PrintFlagsFinal} while planning this phase), with real
 * {@code -Xlog:gc*} output captured to a file - the exercise's "run it under G1, generational ZGC
 * and Shenandoah" requirement, actually proven rather than just documented.
 *
 * <p>Only the G1 run is checked against {@link GcLogParser} (which targets G1's grammar
 * specifically - see its class Javadoc): capturing real ZGC and Shenandoah logs while building this
 * parser showed both use structurally different log grammars from G1 and from each other, so their
 * checks here are deliberately format-agnostic completion checks instead.
 */
class GcMultiCollectorSmokeTest {

  @Test
  @Timeout(60)
  void g1LogsRealParsablePauseEvents() throws Exception {
    List<String> lines = runWorkload("-XX:+UseG1GC", "-Xmx32m", 3_000_000);
    var parser = new GcLogParser();
    var pauses = parser.parsePauses(lines);

    assertFalse(
        pauses.isEmpty(),
        () ->
            "expected at least one real G1 pause event; captured log:\n"
                + String.join("\n", lines));
    assertFalse(parser.heapOccupancyAfterGc(pauses).isEmpty());
    for (var p : pauses) {
      assertTrue(p.durationMillis() >= 0, "duration must not be negative: " + p);
      assertTrue(p.heapTotalKb() > 0, "heap total must be positive: " + p);
    }
  }

  @Test
  @Timeout(60)
  void zgcRunsCleanlyAndProducesGcLogOutput() throws Exception {
    // Real ZGC output looks like "GC(3) Minor Collection (Allocation Rate) 60M(94%)->52M(81%)
    // 0.008s" - percentage occupancy and a trailing `s` duration, not GcLogParser's target shape.
    List<String> lines = runWorkload("-XX:+UseZGC", "-Xmx64m", 3_000_000);
    assertTrue(
        lines.stream().anyMatch(l -> l.contains("Collection")),
        "expected at least one ZGC collection line in the captured log");
  }

  @Test
  @Timeout(60)
  void shenandoahEitherRunsOrIsRejectedByThisJvmBuild() throws Exception {
    // Shenandoah is a property of the JVM *build*, not the OS: some builds omit it, and some
    // (e.g. GraalVM with its Graal JIT) accept the flag but refuse to run with it. So the real
    // workload is the probe, and each outcome has its own assertion - neither is a skip.
    Run run = runWorkloadUnchecked("-XX:+UseShenandoahGC", "-Xmx64m", 3_000_000);
    if (run.exitCode() == 0) {
      // Shenandoah has no separate start/end line pairing at all: every phase is one completion
      // line, e.g. "GC(0) Pause Init Mark (unload classes) 0.087ms".
      assertTrue(
          run.logLines().stream().anyMatch(l -> l.contains("Pause Init Mark")),
          "expected at least one Shenandoah init-mark pause in the captured log");
    } else {
      assertFalse(
          run.output().isBlank(),
          "a JVM that cannot run Shenandoah must say why; exit code " + run.exitCode());
    }
  }

  private record Run(int exitCode, String output, List<String> logLines) {}

  /** Runs the workload as a real child JVM and returns its captured -Xlog:gc* output. */
  private static List<String> runWorkload(String gcFlag, String heapFlag, int ticks)
      throws IOException, InterruptedException {
    Run run = runWorkloadUnchecked(gcFlag, heapFlag, ticks);
    assertEquals(0, run.exitCode(), "workload child process must exit cleanly: " + run.output());
    return run.logLines();
  }

  private static Run runWorkloadUnchecked(String gcFlag, String heapFlag, int ticks)
      throws IOException, InterruptedException {
    Path logFile = Files.createTempFile("gc-", ".log");
    // A JVM that cannot run the requested collector may crash; keep its hs_err file out of the
    // repo.
    Path crashFile = Files.createTempFile("gc-crash-", ".log");
    try {
      var r =
          ForkedJvm.run(
              Duration.ofSeconds(30),
              heapFlag,
              gcFlag,
              "-XX:ErrorFile=" + crashFile,
              "-Xlog:gc*,gc+heap=debug,gc+phases=debug:file=" + logFile,
              "-cp",
              System.getProperty("java.class.path"),
              "dev.sevenrungs.jvminternals.exercise.AllocationWorkload",
              String.valueOf(ticks));
      return new Run(r.exitCode(), r.output(), Files.readAllLines(logFile));
    } finally {
      Files.deleteIfExists(logFile);
      Files.deleteIfExists(crashFile);
    }
  }
}
