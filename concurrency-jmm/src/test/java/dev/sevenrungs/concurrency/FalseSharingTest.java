package dev.sevenrungs.concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Correctness only: the speed difference is hardware-dependent and is printed by {@code main}. */
class FalseSharingTest {

  @Test
  @Timeout(60)
  void bothLayoutsCountExactlyAndTheTimingIsOnlyPositive() throws InterruptedException {
    long n = 2_000_000;
    for (int stride : new int[] {1, FalseSharing.PADDED_STRIDE}) {
      var r = FalseSharing.run(4, stride, n);
      assertEquals(n, r.minCount(), "stride " + stride);
      assertEquals(n, r.maxCount(), "stride " + stride);
      assertTrue(r.nanos() > 0);
    }
  }
}
