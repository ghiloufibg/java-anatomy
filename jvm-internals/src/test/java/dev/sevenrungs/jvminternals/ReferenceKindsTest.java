package dev.sevenrungs.jvminternals;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Each wait is bounded polling on the observable condition (see {@link ReferenceKinds}): a slow
 * machine takes longer, it does not fail spuriously. Soft references are deliberately not tested:
 * when they are cleared depends on a heap-pressure policy, not on reachability alone.
 */
class ReferenceKindsTest {

  private static final Duration LIMIT = Duration.ofSeconds(20);

  @Test
  @Timeout(60)
  void weakReferenceNeverClearedWhileStronglyReachable() throws InterruptedException {
    assertTrue(ReferenceKinds.weakSurvivesWhileStronglyHeld());
  }

  @Test
  @Timeout(60)
  void weakReferenceIsClearedAndEnqueuedWhenUnreachable() throws InterruptedException {
    assertTrue(ReferenceKinds.weakIsClearedAndEnqueuedOnceUnreachable(LIMIT));
  }

  @Test
  @Timeout(60)
  void phantomReferenceNeverExposesItsReferent() throws InterruptedException {
    assertTrue(ReferenceKinds.phantomReferentIsNeverAccessibleButIsEnqueued(LIMIT));
  }

  @Test
  @Timeout(60)
  void cleanerRunsItsActionOnceTheObjectIsUnreachable() throws InterruptedException {
    assertTrue(ReferenceKinds.cleanerRunsItsActionAfterTheObjectBecomesUnreachable(LIMIT));
  }
}
