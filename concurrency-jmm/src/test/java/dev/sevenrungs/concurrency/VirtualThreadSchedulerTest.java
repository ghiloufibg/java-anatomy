package dev.sevenrungs.concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.testkit.ForkedJvm;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class VirtualThreadSchedulerTest {

  @Test
  @Timeout(120)
  void withOneCarrierEveryVirtualThreadSharesItAndBlockingUnmounts() throws Exception {
    // The scheduler is configured at JVM start, so the experiment needs its own JVM.
    var r =
        ForkedJvm.run(
            Duration.ofSeconds(60),
            "--enable-preview",
            "-Djdk.virtualThreadScheduler.parallelism=1",
            "-Djdk.virtualThreadScheduler.maxPoolSize=1",
            "-cp",
            System.getProperty("java.class.path"),
            "dev.sevenrungs.concurrency.VirtualThreadScheduler");
    assertEquals(0, r.exitCode(), r.output());
    String line = r.lastLine();
    assertTrue(line.contains("dependent finished=true"), "A must have unmounted: " + line);
    assertTrue(line.contains("distinct carriers=1"), "one carrier by configuration: " + line);
    assertTrue(line.contains("virtual threads=52"), line);
  }

  @Test
  @Timeout(60)
  void aVirtualThreadReportsACarrierOnlyWhileMounted() throws Exception {
    Thread t = Thread.ofVirtual().unstarted(() -> {});
    assertEquals("<unmounted>", VirtualThreadScheduler.carrierOf(t));
    assertTrue(t.isVirtual());
  }
}
