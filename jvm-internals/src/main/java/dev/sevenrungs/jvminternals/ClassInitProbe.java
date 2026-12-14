package dev.sevenrungs.jvminternals;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

/**
 * Class initialization (JLS 12.4, JVMS 5.5): <em>when</em> {@code <clinit>} runs, and how it can
 * deadlock. Initialization is triggered by the first of: {@code new}, a static method call, a
 * non-constant static field read or write, or initialization of a subclass. It is <b>not</b>
 * triggered by reading a compile-time constant ({@code static final int X = 5}), by naming the
 * class in a literal, or by {@code Class.forName(name, false, loader)}.
 */
public final class ClassInitProbe {

  /** Everything the probe classes write to, in order. */
  public static final List<String> LOG = new CopyOnWriteArrayList<>();

  /** Superclass: its initializer must run before a subclass's. */
  public static class Base {
    static {
      LOG.add("Base.<clinit>");
    }

    public static void touch() {}
  }

  /** Subclass: initializing it initializes {@link Base} first. */
  public static class Derived extends Base {
    static {
      LOG.add("Derived.<clinit>");
    }

    public static final int CONSTANT = 5; // compile-time constant: inlined, no initialization
    public static int nonConstant = compute(); // not a constant: reading it initializes

    static int compute() {
      LOG.add("Derived.compute");
      return 7;
    }
  }

  /** Never touched except by a constant read: its initializer must never run. */
  public static class Untouched {
    static {
      LOG.add("Untouched.<clinit>");
    }

    public static final String NAME = "untouched";
  }

  /** Two classes whose initializers each need the other: a deadlock by construction. */
  public static final class Gate {
    static final CountDownLatch X_STARTED = new CountDownLatch(1);
    static final CountDownLatch Y_STARTED = new CountDownLatch(1);

    private Gate() {}
  }

  public static final class X {
    static final int VALUE;

    static {
      Gate.X_STARTED.countDown();
      await(Gate.Y_STARTED); // make sure Y's thread is inside Y.<clinit> before we need Y
      VALUE = Y.VALUE + 1; // needs Y initialized: blocks on Y's initialization lock
    }
  }

  public static final class Y {
    static final int VALUE;

    static {
      Gate.Y_STARTED.countDown();
      await(Gate.X_STARTED);
      VALUE = X.VALUE + 1; // needs X initialized: blocks on X's initialization lock
    }
  }

  private static void consume(int ignored) {}

  private static void await(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** Result of starting the two threads. */
  public record DeadlockResult(boolean xThreadAlive, boolean yThreadAlive) {}

  /**
   * Starts one daemon thread that initializes X and one that initializes Y, waits {@code millis}
   * milliseconds, and reports whether either finished. Both threads stay blocked forever, which is
   * why they are daemons: they cannot be interrupted out of class initialization.
   */
  public static DeadlockResult deadlock(long millis) throws InterruptedException {
    Thread tx = Thread.ofPlatform().daemon().name("init-X").start(() -> consume(X.VALUE));
    Thread ty = Thread.ofPlatform().daemon().name("init-Y").start(() -> consume(Y.VALUE));
    tx.join(millis);
    ty.join(millis);
    return new DeadlockResult(tx.isAlive(), ty.isAlive());
  }

  public static void main(String[] args) throws Exception {
    LOG.clear();
    int c = Derived.CONSTANT;
    String n = Untouched.NAME;
    System.out.println("after reading two constants: " + LOG + " (" + c + ", " + n + ")");
    int v = Derived.nonConstant;
    System.out.println("after reading a non-constant static: " + LOG + " (" + v + ")");
    DeadlockResult d = deadlock(1500);
    System.out.println(
        "init deadlock: X thread alive="
            + d.xThreadAlive()
            + ", Y thread alive="
            + d.yThreadAlive());
    long[] found = java.lang.management.ManagementFactory.getThreadMXBean().findDeadlockedThreads();
    System.out.println("ThreadMXBean.findDeadlockedThreads() sees it: " + (found != null));
  }
}
