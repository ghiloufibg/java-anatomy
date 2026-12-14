package dev.sevenrungs.jvminternals;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Asserts the qualitative split only. TLAB sizes are adaptive and differ by collector, heap and CPU
 * count; the JFR allocation events are also *sampled by design*, so counts are never asserted.
 */
class TlabWatchTest {

  @Test
  @Timeout(90)
  void smallObjectsRefillTlabsAndAHugeArrayBypassesThem() throws InterruptedException {
    var r = TlabWatch.observe(300_000, 4, 16 * 1024 * 1024);

    assertFalse(r.inNewTlab().isEmpty(), "ordinary allocation must refill TLABs");
    for (var a : r.inNewTlab()) {
      assertTrue(a.tlabSize() > 0 && a.allocationSize() > 0, a.toString());
      assertTrue(
          a.tlabSize() >= a.allocationSize(), "an object must fit the TLAB it triggered: " + a);
    }

    assertFalse(r.outsideTlab().isEmpty(), "a 16 MB array cannot come out of a TLAB");
    assertTrue(
        r.outsideTlab().stream().anyMatch(a -> a.allocationSize() >= 16L * 1024 * 1024),
        "the huge array must be among the outside-TLAB allocations: " + r.outsideTlab());
  }
}
