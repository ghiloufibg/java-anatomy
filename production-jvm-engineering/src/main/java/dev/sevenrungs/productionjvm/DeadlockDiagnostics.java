package dev.sevenrungs.productionjvm;

// Finding a monitor deadlock the way production tooling does: ThreadMXBean, the API behind jstack's
// "Found one Java-level deadlock" section. Works the same on every OS, in-process or (via JMX) in
// another JVM.
//
// What it can and cannot see: ThreadMXBean tracks Java monitors and java.util.concurrent ownable
// synchronizers (e.g. ReentrantLock). It does NOT see a class-initialization deadlock (see
// jvm-internals ClassInitProbe, which measured that), nor a deadlock through native locks.
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public final class DeadlockDiagnostics {

  private DeadlockDiagnostics() {}

  /** The two threads of a deliberately deadlocked pair, so a caller can look for them by name. */
  public record Scenario(String firstThreadName, String secondThreadName) {}

  /**
   * Starts two daemon threads that take two monitors in opposite orders, each only after the other
   * has taken its first one (latches, not sleeps, so the interleaving is certain).
   */
  public static Scenario startDeadlock(String namePrefix) throws InterruptedException {
    Object a = new Object();
    Object b = new Object();
    CountDownLatch bothHoldFirst = new CountDownLatch(2);
    String n1 = namePrefix + "-1";
    String n2 = namePrefix + "-2";
    Thread.ofPlatform().daemon().name(n1).start(() -> lockInOrder(a, b, bothHoldFirst));
    Thread.ofPlatform().daemon().name(n2).start(() -> lockInOrder(b, a, bothHoldFirst));
    return new Scenario(n1, n2);
  }

  private static void lockInOrder(Object first, Object second, CountDownLatch bothHoldFirst) {
    synchronized (first) {
      bothHoldFirst.countDown();
      try {
        bothHoldFirst.await();
      } catch (InterruptedException e) {
        return;
      }
      synchronized (second) {
        // never reached
      }
    }
  }

  /** Names of threads the JVM reports as deadlocked on monitors or ownable synchronizers. */
  public static List<String> deadlockedThreadNames() {
    ThreadMXBean mx = ManagementFactory.getThreadMXBean();
    long[] ids = mx.findDeadlockedThreads();
    List<String> names = new ArrayList<>();
    if (ids != null) for (ThreadInfo ti : mx.getThreadInfo(ids)) names.add(ti.getThreadName());
    return names;
  }

  /**
   * A thread dump of the deadlocked threads: what each is blocked on and who owns it - the lines
   * you read in a jstack report.
   */
  public static String describeDeadlock() {
    ThreadMXBean mx = ManagementFactory.getThreadMXBean();
    long[] ids = mx.findDeadlockedThreads();
    if (ids == null) return "no deadlock";
    StringBuilder sb = new StringBuilder();
    for (ThreadInfo ti : mx.getThreadInfo(ids, true, true)) {
      sb.append('"').append(ti.getThreadName()).append("\" ").append(ti.getThreadState());
      sb.append(" waiting for ").append(ti.getLockName());
      sb.append(" held by \"").append(ti.getLockOwnerName()).append("\"\n");
    }
    return sb.toString();
  }
}
