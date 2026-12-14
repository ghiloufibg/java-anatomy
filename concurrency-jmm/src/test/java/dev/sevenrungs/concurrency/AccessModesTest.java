package dev.sevenrungs.concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Asserts only what the memory model guarantees. What opaque access or a non-atomic counter
 * <em>happens</em> to do depends on the CPU and JIT, so those are exercised for termination and
 * sanity but never asserted on.
 */
class AccessModesTest {

  @Test
  @Timeout(60)
  void releaseAcquireNeverShowsTheFlagWithoutTheData() throws InterruptedException {
    var r = AccessModes.messagePassing(20_000, AccessModes.Mode.RELEASE_ACQUIRE);
    assertEquals(20_000, r.trials());
    assertEquals(0, r.violations(), "release/acquire forbids seeing the flag but stale data");
  }

  @Test
  @Timeout(60)
  void opaqueModeTerminatesAndReportsASaneCount() throws InterruptedException {
    // The flag write is guaranteed to become visible eventually (so the spin ends), but ordering
    // with the plain data write is not guaranteed: the count is printed by main, not asserted.
    var r = AccessModes.messagePassing(5_000, AccessModes.Mode.OPAQUE);
    assertTrue(r.violations() >= 0 && r.violations() <= r.trials());
  }

  @Test
  @Timeout(60)
  void getAndAddIsExactUnderContention() throws InterruptedException {
    assertEquals(8L * 50_000, AccessModes.atomicCounter(8, 50_000));
  }

  @Test
  @Timeout(60)
  void getThenSetNeverExceedsTheTotalButMayLoseUpdates() throws InterruptedException {
    long result = AccessModes.plainCounter(8, 50_000);
    // Never more than the true total (each thread only ever writes read+1); fewer is allowed and
    // typical, but how many are lost is timing dependent, so it is not asserted.
    assertTrue(result > 0 && result <= 8L * 50_000, "result: " + result);
  }
}
