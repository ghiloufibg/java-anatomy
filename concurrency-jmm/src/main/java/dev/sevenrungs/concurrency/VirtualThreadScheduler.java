package dev.sevenrungs.concurrency;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * What runs a virtual thread: a small pool of ordinary "carrier" threads (a {@code ForkJoinPool}).
 * A virtual thread is <em>mounted</em> on a carrier while it runs and <em>unmounted</em> when it
 * blocks (sleep, park, I/O on a supported API), freeing the carrier for another virtual thread.
 *
 * <p>Run this class in a JVM started with {@code -Djdk.virtualThreadScheduler.parallelism=1
 * -Djdk.virtualThreadScheduler.maxPoolSize=1} and the whole scheduler is one carrier. That makes
 * two facts visible with no timing at all:
 *
 * <ol>
 *   <li>Every virtual thread reports the same carrier thread.
 *   <li>A virtual thread that blocks must unmount, or a dependent one could never run: here A waits
 *       for B, B runs on the only carrier, so the program can finish only if A really unmounted.
 * </ol>
 *
 * <p>(Pre-JDK-24, a virtual thread blocking inside {@code synchronized} <em>pinned</em> its carrier
 * and this would have hung; JEP 491 removed that for monitors. {@link PinDemo} shows the pinning
 * side.)
 */
public final class VirtualThreadScheduler {

  private VirtualThreadScheduler() {}

  /** What the run observed. */
  public record Observation(
      boolean dependentFinished, List<String> carrierNames, int virtualThreadsRun) {}

  /** The carrier a virtual thread is currently mounted on, parsed from its {@code toString()}. */
  static String carrierOf(Thread virtual) {
    // e.g. "VirtualThread[#22]/runnable@ForkJoinPool-1-worker-1"
    String s = virtual.toString();
    int at = s.indexOf('@');
    return at < 0 ? "<unmounted>" : s.substring(at + 1);
  }

  /** Runs {@code count} virtual threads plus a blocked-waiter pair; returns what was observed. */
  public static Observation run(int count) throws InterruptedException {
    TreeSet<String> carriers = new TreeSet<>();
    CountDownLatch bRan = new CountDownLatch(1);
    CountDownLatch aDone = new CountDownLatch(1);

    Thread a =
        Thread.ofVirtual()
            .start(
                () -> {
                  synchronized (carriers) {
                    carriers.add(carrierOf(Thread.currentThread()));
                  }
                  try {
                    bRan.await(); // blocks: must unmount, because B needs the only carrier
                  } catch (InterruptedException e) {
                    return;
                  }
                  aDone.countDown();
                });
    Thread b =
        Thread.ofVirtual()
            .start(
                () -> {
                  synchronized (carriers) {
                    carriers.add(carrierOf(Thread.currentThread()));
                  }
                  bRan.countDown();
                });

    List<Thread> others = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      others.add(
          Thread.ofVirtual()
              .start(
                  () -> {
                    synchronized (carriers) {
                      carriers.add(carrierOf(Thread.currentThread()));
                    }
                  }));
    }
    for (Thread t : others) t.join();
    b.join();
    boolean finished = aDone.await(30, TimeUnit.SECONDS);
    if (finished) a.join();
    return new Observation(finished, List.copyOf(carriers), count + 2);
  }

  public static void main(String[] args) throws InterruptedException {
    Observation o = run(50);
    System.out.printf(
        Locale.ROOT,
        "dependent finished=%b, virtual threads=%d, distinct carriers=%d %s%n",
        o.dependentFinished(),
        o.virtualThreadsRun(),
        o.carrierNames().size(),
        o.carrierNames());
  }
}
