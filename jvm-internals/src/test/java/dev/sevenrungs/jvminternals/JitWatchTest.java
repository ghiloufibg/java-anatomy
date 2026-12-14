package dev.sevenrungs.jvminternals;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Asserts only invariants of the observation itself. Which tiers a method visits, in what order,
 * and whether it is compiled by C2 or another compiler (GraalVM uses its own) depends on the JVM
 * build and timing, so none of that is asserted.
 */
class JitWatchTest {

  @Test
  @Timeout(60)
  void aHotLoopIsCompiledAndEveryCompilationIsWellFormed() throws InterruptedException {
    var report = JitWatch.observe(Duration.ofSeconds(30));

    assertFalse(
        report.compilations().isEmpty(), "a hot loop must be compiled within 30s: " + report);
    for (var c : report.compilations()) {
      assertTrue(
          c.level() >= 1 && c.level() <= 4, "tier must be 1..4 (0 is the interpreter): " + c);
      assertFalse(c.compiler().isBlank(), "compiler must be named: " + c);
    }
    assertTrue(report.workResult() != 0, "the hot method must actually have run");
  }
}
