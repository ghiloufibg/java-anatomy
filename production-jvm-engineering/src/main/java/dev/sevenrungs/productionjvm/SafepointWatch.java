package dev.sevenrungs.productionjvm;

// Time-to-safepoint and safepoint duration from JFR, instead of -Xlog:safepoint text. A safepoint
// is a moment when every Java thread is stopped so the VM can do work that needs a consistent heap
// (GC phases, deoptimization, class redefinition). Long safepoints show up as application pauses
// that are not GC. jdk.SafepointBegin's duration covers the whole stop;
// jdk.SafepointStateSynchronization
// breaks out how long it took to bring every thread to a halt (the "time to safepoint").
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import jdk.jfr.consumer.RecordingStream;

public final class SafepointWatch {

  /** One observed safepoint. */
  public record Safepoint(long id, long durationNanos, int totalThreads) {}

  private SafepointWatch() {}

  /**
   * Records safepoints while calling {@code System.gc()} until at least one is seen or {@code
   * timeout} elapses (an explicit GC always needs a safepoint, so one is expected quickly).
   */
  public static List<Safepoint> observeDuringGc(Duration timeout) throws InterruptedException {
    List<Safepoint> seen = new CopyOnWriteArrayList<>();
    try (var rs = new RecordingStream()) {
      rs.enable("jdk.SafepointBegin").withThreshold(Duration.ZERO);
      rs.onEvent(
          "jdk.SafepointBegin",
          e ->
              seen.add(
                  new Safepoint(
                      e.getLong("safepointId"),
                      e.getDuration().toNanos(),
                      e.getInt("totalThreadCount"))));
      rs.startAsync();
      long deadline = System.nanoTime() + timeout.toNanos();
      while (seen.isEmpty() && System.nanoTime() < deadline) {
        System.gc();
        Thread.sleep(50);
      }
      rs.stop();
    }
    return List.copyOf(seen);
  }
}
