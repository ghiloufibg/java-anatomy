package dev.sevenrungs.compilertooling.profiler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.testkit.ForkedJvm;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Runs {@link AllocationBenchmarks} for real through JMH's own {@code Main} entry point, with the
 * shortest possible profile, in a real forked child JVM - not an in-process call. JMH's own
 * per-benchmark {@code @Fork(1)} already forks a genuinely fresh child JVM for every benchmark
 * method, so driving the real benchmark class through the real JMH harness - just with a minimal
 * profile - both smoke-tests correctness and matches how {@link AllocationAgentTest} verifies the
 * agent path. See {@link AgentProcessSupport}'s Javadoc for why every check in this phase's tests
 * forks real JVMs rather than defining instrumented classes in-process.
 */
class AllocationBenchmarkSmokeTest {

  @Test
  @Timeout(120)
  void allFourVariantsRunCleanlyUnderARealMinimalJmhPass() throws Exception {
    String classpath = System.getProperty("java.class.path");

    Process process =
        ForkedJvm.start(
            "-cp",
            classpath,
            "org.openjdk.jmh.Main",
            "AllocationBenchmarks",
            "-f",
            "1",
            "-wi",
            "1",
            "-i",
            "1",
            "-w",
            "200ms",
            "-r",
            "200ms");

    var result = ForkedJvm.await(process, Duration.ofSeconds(100));
    String output = result.output();
    assertEquals(0, result.exitCode(), "JMH run must exit cleanly; output: " + output);

    for (String benchmark : new String[] {"baseline", "classFileApi", "asm", "byteBuddy"}) {
      assertTrue(
          output.contains("AllocationBenchmarks." + benchmark),
          "expected a result line for " + benchmark + "; output: " + output);
    }
  }
}
