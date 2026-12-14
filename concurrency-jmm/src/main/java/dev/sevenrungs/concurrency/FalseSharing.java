package dev.sevenrungs.concurrency;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Locale;

/**
 * False sharing: two threads write two <em>different</em> variables that happen to sit in the same
 * cache line (typically 64 bytes). The hardware moves whole lines between cores, so each write
 * invalidates the other core's copy and the threads slow each other down despite sharing no data.
 *
 * <p>Both runs below do identical work on identical {@code long[]} slots; only the distance between
 * the two slots differs: adjacent (8 bytes apart, one cache line) versus {@value #PADDED_STRIDE}
 * slots apart (128 bytes, two lines on any common CPU). Opaque writes stop the JIT from hoisting
 * the loop into a register, so every iteration really stores to memory.
 *
 * <p>What is asserted by the test: the final counts are exact in both layouts (correctness never
 * differs). What is only <em>printed</em>: the times and their ratio, because they depend on the
 * CPU, its cache-line size, whether the two threads land on cores that share a cache, and load. On
 * a single-core machine there is nothing to contend and the ratio is about 1. With only two threads
 * the effect can be too small to see above noise (measured: about 1.0-1.2x); it grows with the
 * number of threads sharing the line.
 */
public final class FalseSharing {

  /** 16 longs = 128 bytes: comfortably more than one 64-byte cache line. */
  public static final int PADDED_STRIDE = 16;

  private static final VarHandle SLOT = MethodHandles.arrayElementVarHandle(long[].class);

  /** Smallest and largest per-thread count (both must equal the iterations), and the wall time. */
  public record Run(long minCount, long maxCount, long nanos) {}

  private FalseSharing() {}

  /**
   * Each of {@code threads} threads performs {@code iterations} opaque increments of its own slot.
   */
  public static Run run(int threads, int stride, long iterations) throws InterruptedException {
    long[] slots = new long[stride * threads + 1];
    Thread[] ts = new Thread[threads];
    for (int t = 0; t < threads; t++) {
      int index = t * stride;
      ts[t] = Thread.ofPlatform().unstarted(() -> hammer(slots, index, iterations));
    }
    long start = System.nanoTime();
    for (Thread t : ts) t.start();
    for (Thread t : ts) t.join();
    long elapsed = System.nanoTime() - start;
    long min = Long.MAX_VALUE;
    long max = Long.MIN_VALUE;
    for (int t = 0; t < threads; t++) {
      min = Math.min(min, slots[t * stride]);
      max = Math.max(max, slots[t * stride]);
    }
    return new Run(min, max, elapsed);
  }

  private static void hammer(long[] slots, int index, long iterations) {
    for (long i = 0; i < iterations; i++) {
      SLOT.setOpaque(slots, index, (long) SLOT.getOpaque(slots, index) + 1);
    }
  }

  public static void main(String[] args) throws InterruptedException {
    long iterations = 50_000_000L;
    int maxThreads = Math.min(8, Math.max(2, Runtime.getRuntime().availableProcessors()));
    run(maxThreads, 1, 1_000_000); // warm up both code paths
    run(maxThreads, PADDED_STRIDE, 1_000_000);

    System.out.printf(Locale.ROOT, "processors=%d%n", Runtime.getRuntime().availableProcessors());
    for (int threads = 2; threads <= maxThreads; threads *= 2) {
      Run adjacent = run(threads, 1, iterations);
      Run padded = run(threads, PADDED_STRIDE, iterations);
      System.out.printf(
          Locale.ROOT,
          "threads=%d adjacent=%d ms padded=%d ms ratio=%.2fx%n",
          threads,
          adjacent.nanos() / 1_000_000,
          padded.nanos() / 1_000_000,
          (double) adjacent.nanos() / padded.nanos());
    }
  }
}
