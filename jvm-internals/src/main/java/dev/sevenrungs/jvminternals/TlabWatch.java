package dev.sevenrungs.jvminternals;

// Thread-local allocation buffers (TLABs): why `new` is fast. Each Java thread owns a private chunk
// of eden; allocating is a pointer bump inside it, with no lock or atomic operation. Only when the
// chunk is full does the thread ask the heap for a fresh one (jdk.ObjectAllocationInNewTLAB). An
// object too large for a TLAB is allocated straight in the shared heap, slower and contended
// (jdk.ObjectAllocationOutsideTLAB).
//
// This class observes both through JFR events rather than inferring them from timings. The sizes
// are chosen by the JVM (adaptively, per thread) and differ by collector, heap size and CPU count,
// so they are reported, never asserted: only the qualitative split - small objects refill TLABs, a
// huge array bypasses them - is.
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingStream;

public final class TlabWatch {

  /** One allocation event. {@code tlabSize} is 0 for allocations outside a TLAB. */
  public record Allocation(String objectClass, long allocationSize, long tlabSize) {}

  /** What an allocation workload did. */
  public record Report(List<Allocation> inNewTlab, List<Allocation> outsideTlab) {}

  /** Kept reachable so the JIT cannot delete the allocations as dead code. */
  static volatile Object sink;

  private TlabWatch() {}

  /**
   * Allocates {@code smallObjects} small arrays and then {@code hugeArrays} arrays of {@code
   * hugeBytes} each, recording TLAB events throughout.
   */
  public static Report observe(int smallObjects, int hugeArrays, int hugeBytes)
      throws InterruptedException {
    List<Allocation> in = new CopyOnWriteArrayList<>();
    List<Allocation> out = new CopyOnWriteArrayList<>();
    try (var rs = new RecordingStream()) {
      rs.enable("jdk.ObjectAllocationInNewTLAB");
      rs.enable("jdk.ObjectAllocationOutsideTLAB");
      rs.onEvent("jdk.ObjectAllocationInNewTLAB", e -> in.add(of(e, true)));
      rs.onEvent("jdk.ObjectAllocationOutsideTLAB", e -> out.add(of(e, false)));
      rs.startAsync();

      for (int i = 0; i < smallObjects; i++) sink = new byte[64];
      for (int i = 0; i < hugeArrays; i++) sink = new byte[hugeBytes];

      // Events are delivered asynchronously: wait for the observable, not for a fixed time.
      long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
      while ((in.isEmpty() || (hugeArrays > 0 && out.isEmpty())) && System.nanoTime() < deadline) {
        Thread.sleep(50);
      }
      Thread.sleep(300);
      rs.stop();
    }
    return new Report(List.copyOf(in), List.copyOf(out));
  }

  private static Allocation of(RecordedEvent e, boolean inTlab) {
    return new Allocation(
        e.getClass("objectClass").getName(),
        e.getLong("allocationSize"),
        inTlab ? e.getLong("tlabSize") : 0);
  }

  public static void main(String[] args) throws InterruptedException {
    Report r = observe(300_000, 4, 16 * 1024 * 1024);
    System.out.println("new-TLAB events (refills): " + r.inNewTlab().size());
    r.inNewTlab().stream().findFirst().ifPresent(a -> System.out.println("  e.g. " + a));
    System.out.println("outside-TLAB events (too big for a TLAB): " + r.outsideTlab().size());
    r.outsideTlab().stream().findFirst().ifPresent(a -> System.out.println("  e.g. " + a));
  }
}
