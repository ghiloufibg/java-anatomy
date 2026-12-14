package dev.sevenrungs.concurrency;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.Locale;

/**
 * VarHandle access modes (JEP 193), one guarantee at a time.
 *
 * <p><b>Message passing.</b> A writer stores {@code data = 42} with a plain write, then publishes
 * {@code flag = 1}. A reader spins until it sees the flag, then reads {@code data}. Seeing the flag
 * but a stale {@code data} is a <em>violation</em>.
 *
 * <ul>
 *   <li>{@link Mode#RELEASE_ACQUIRE}: {@code setRelease}/{@code getAcquire}. The release store
 *       happens-before the acquire load that reads it (JLS §17.4.5 via the VarHandle spec), so
 *       violations are <b>forbidden</b>, on every CPU.
 *   <li>{@link Mode#OPAQUE}: {@code setOpaque}/{@code getOpaque}. Guarantees only that the flag
 *       write is eventually seen and that accesses to <em>that one variable</em> are coherent; it
 *       says nothing about ordering with {@code data}. Violations are <b>allowed</b>. Whether they
 *       ever appear depends on the CPU (x86-64 is strongly ordered and rarely shows them; weaker
 *       hardware may) and on the JIT, so this repo prints that count and never asserts on it.
 * </ul>
 *
 * <p><b>Atomicity.</b> {@link #atomicCounter} uses {@code getAndAdd} (a single atomic
 * read-modify-write: exact). {@link #plainCounter} does {@code get} then {@code set} (two separate
 * accesses: updates are lost). The first is asserted exact; the second's loss is printed, because
 * how much is lost depends on timing.
 */
public final class AccessModes {

  /** Which access modes the message-passing trial uses for the flag. */
  public enum Mode {
    RELEASE_ACQUIRE,
    OPAQUE
  }

  /** Counts from a run of message-passing trials. */
  public record MpResult(long trials, long violations) {}

  static final VarHandle DATA;
  static final VarHandle FLAG;
  static final VarHandle COUNTER;

  static {
    try {
      var l = MethodHandles.lookup();
      DATA = l.findVarHandle(AccessModes.class, "data", int.class);
      FLAG = l.findVarHandle(AccessModes.class, "flag", int.class);
      COUNTER = l.findVarHandle(AccessModes.class, "counter", long.class);
    } catch (ReflectiveOperationException e) {
      throw new ExceptionInInitializerError(e);
    }
  }

  int data;
  int flag;
  long counter;

  /** Runs {@code trials} message-passing trials and counts stale reads after seeing the flag. */
  public static MpResult messagePassing(int trials, Mode mode) throws InterruptedException {
    long violations = 0;
    for (int i = 0; i < trials; i++) {
      var s = new AccessModes();
      int[] seen = new int[1];
      Thread reader =
          Thread.ofPlatform()
              .start(
                  () -> {
                    if (mode == Mode.RELEASE_ACQUIRE) {
                      while ((int) FLAG.getAcquire(s) == 0) Thread.onSpinWait();
                    } else {
                      while ((int) FLAG.getOpaque(s) == 0) Thread.onSpinWait();
                    }
                    seen[0] = (int) DATA.get(s); // plain read, ordered only by the flag read above
                  });
      Thread writer =
          Thread.ofPlatform()
              .start(
                  () -> {
                    DATA.set(s, 42); // plain write
                    if (mode == Mode.RELEASE_ACQUIRE) FLAG.setRelease(s, 1);
                    else FLAG.setOpaque(s, 1);
                  });
      writer.join();
      reader.join();
      if (seen[0] != 42) violations++;
    }
    return new MpResult(trials, violations);
  }

  /** {@code threads} threads each add 1, {@code perThread} times, with one atomic RMW per add. */
  public static long atomicCounter(int threads, int perThread) throws InterruptedException {
    var s = new AccessModes();
    runAll(
        threads,
        () -> {
          for (int i = 0; i < perThread; i++) COUNTER.getAndAdd(s, 1L);
        });
    return (long) COUNTER.getVolatile(s);
  }

  /** Same, but as a separate read then write: concurrent updates overwrite each other. */
  public static long plainCounter(int threads, int perThread) throws InterruptedException {
    var s = new AccessModes();
    runAll(
        threads,
        () -> {
          for (int i = 0; i < perThread; i++) COUNTER.set(s, (long) COUNTER.get(s) + 1L);
        });
    return (long) COUNTER.getVolatile(s);
  }

  private static void runAll(int threads, Runnable body) throws InterruptedException {
    Thread[] ts = new Thread[threads];
    for (int i = 0; i < threads; i++) ts[i] = Thread.ofPlatform().start(body);
    for (Thread t : ts) t.join();
  }

  public static void main(String[] args) throws InterruptedException {
    int trials = args.length > 0 && !args[0].isBlank() ? Integer.parseInt(args[0]) : 100_000;
    System.out.printf(
        Locale.ROOT,
        "processors=%d trials=%d%n",
        Runtime.getRuntime().availableProcessors(),
        trials);
    for (Mode mode : Mode.values()) {
      MpResult r = messagePassing(trials, mode);
      System.out.printf(
          Locale.ROOT, "%-16s stale reads after seeing flag: %d%n", mode, r.violations());
    }
    int threads = Math.max(2, Runtime.getRuntime().availableProcessors());
    int per = 200_000;
    long expected = (long) threads * per;
    System.out.printf(
        Locale.ROOT,
        "getAndAdd: %d / %d    get-then-set: %d / %d (lost updates are timing dependent)%n",
        atomicCounter(threads, per),
        expected,
        plainCounter(threads, per),
        expected);
  }
}
