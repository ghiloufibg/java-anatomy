package dev.sevenrungs.productionjvm;

// A MODEL of HotSpot's default-collector and default-heap ergonomics, not an observation of them.
// It encodes the documented rules so you can predict a container's GC before the pager goes off;
// ContainerProfileTest then checks the model against real child JVMs wherever they can reproduce
// the inputs, and the README records where they cannot.
//
// The rules (JDK 25, no GC flags given):
//  - "server-class machine" = at least 2 available processors AND at least ~1792 MB of memory
//    (src/hotspot/share/runtime/os.cpp, os::is_server_class_machine(); the memory floor is
//    "2 GB minus 256 MB" so a nominal 2 GB box still qualifies).
//  - server-class => G1 (JEP 248); otherwise => Serial (src/hotspot/share/gc/shared/gcConfig.cpp).
//  - default max heap = 1/4 of memory (MaxRAMPercentage=25).
public final class GcSelectionModel {

  /** What the model predicts for a container of a given size. */
  public record Prediction(String collector, long maxHeapBytes) {}

  static final long SERVER_CLASS_MIN_MEMORY_BYTES = 1792L * 1024 * 1024;
  static final int SERVER_CLASS_MIN_CPUS = 2;

  private GcSelectionModel() {}

  public static Prediction predict(int cpus, long memoryBytes) {
    boolean serverClass =
        cpus >= SERVER_CLASS_MIN_CPUS && memoryBytes >= SERVER_CLASS_MIN_MEMORY_BYTES;
    return new Prediction(serverClass ? "G1" : "Serial", memoryBytes / 4);
  }
}
