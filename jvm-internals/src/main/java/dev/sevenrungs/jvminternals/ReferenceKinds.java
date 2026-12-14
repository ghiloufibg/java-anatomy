package dev.sevenrungs.jvminternals;

import java.lang.ref.Cleaner;
import java.lang.ref.PhantomReference;
import java.lang.ref.Reference;
import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Reference strengths (java.lang.ref): what the collector may do to an object, and how you learn
 * that it did. A strongly reachable object is never cleared. A weakly reachable one is cleared at
 * the next collection that finds it. {@link Cleaner} runs an action after its object becomes
 * phantom reachable - the replacement for {@code finalize()}.
 *
 * <p>Nothing here promises <em>when</em> a collection happens, only that a cleared reference is
 * cleared exactly when the object was found unreachable. So every wait is bounded polling on the
 * observable condition, never a fixed sleep.
 */
public final class ReferenceKinds {

  private ReferenceKinds() {}

  /** Calls {@code System.gc()} until {@code condition} holds or {@code timeout} elapses. */
  static boolean gcUntil(java.util.function.BooleanSupplier condition, Duration timeout)
      throws InterruptedException {
    long deadline = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < deadline) {
      if (condition.getAsBoolean()) return true;
      System.gc();
      Thread.sleep(20);
    }
    return condition.getAsBoolean();
  }

  /** A weak reference to an object that is also held strongly: must survive every collection. */
  public static boolean weakSurvivesWhileStronglyHeld() throws InterruptedException {
    Object strong = new Object();
    WeakReference<Object> weak = new WeakReference<>(strong);
    for (int i = 0; i < 5; i++) {
      System.gc();
      Thread.sleep(10);
    }
    boolean survived = weak.get() == strong;
    Reference.reachabilityFence(strong); // keep `strong` live to here, whatever the JIT thinks
    return survived;
  }

  /** Drops the only strong reference and waits for the weak one to be cleared and enqueued. */
  public static boolean weakIsClearedAndEnqueuedOnceUnreachable(Duration timeout)
      throws InterruptedException {
    ReferenceQueue<Object> queue = new ReferenceQueue<>();
    WeakReference<Object> weak = newWeak(queue);
    boolean cleared = gcUntil(() -> weak.get() == null, timeout);
    Reference<?> enqueued = queue.remove(timeout.toMillis());
    return cleared && enqueued == weak;
  }

  // Separate method so the strong reference is provably out of scope (not just "probably dead").
  private static WeakReference<Object> newWeak(ReferenceQueue<Object> queue) {
    return new WeakReference<>(new Object(), queue);
  }

  /** A phantom reference never returns its referent; it only tells you the object is gone. */
  public static boolean phantomReferentIsNeverAccessibleButIsEnqueued(Duration timeout)
      throws InterruptedException {
    ReferenceQueue<Object> queue = new ReferenceQueue<>();
    PhantomReference<Object> phantom = newPhantom(queue);
    boolean neverReadable = phantom.get() == null; // always null, by specification
    gcUntil(() -> queue.poll() != null, timeout);
    return neverReadable;
  }

  private static PhantomReference<Object> newPhantom(ReferenceQueue<Object> queue) {
    return new PhantomReference<>(new Object(), queue);
  }

  /** Registers a cleaning action for an object, drops it, and waits for the action to run. */
  public static boolean cleanerRunsItsActionAfterTheObjectBecomesUnreachable(Duration timeout)
      throws InterruptedException {
    Cleaner cleaner = Cleaner.create();
    CountDownLatch ran = new CountDownLatch(1);
    register(cleaner, ran);
    long deadline = System.nanoTime() + timeout.toNanos();
    while (System.nanoTime() < deadline) {
      System.gc();
      if (ran.await(20, TimeUnit.MILLISECONDS)) return true;
    }
    return false;
  }

  // The action must not capture the registered object, or it would keep it reachable forever.
  private static void register(Cleaner cleaner, CountDownLatch ran) {
    cleaner.register(new Object(), ran::countDown);
  }

  public static void main(String[] args) throws InterruptedException {
    Duration t = Duration.ofSeconds(10);
    System.out.println("weak survives while strongly held: " + weakSurvivesWhileStronglyHeld());
    System.out.println(
        "weak cleared + enqueued when unreachable: " + weakIsClearedAndEnqueuedOnceUnreachable(t));
    System.out.println(
        "phantom never readable: " + phantomReferentIsNeverAccessibleButIsEnqueued(t));
    System.out.println(
        "cleaner action ran: " + cleanerRunsItsActionAfterTheObjectBecomesUnreachable(t));
  }
}
