package dev.sevenrungs.jvminternals;

// Watching the JIT without PrintCompilation: HotSpot's own flight recorder emits an event every
// time it finishes compiling a method (jdk.Compilation: compile level, OSR or not, which compiler)
// and every time compiled code is thrown away (jdk.Deoptimization: reason, action). Unlike
// -XX:+PrintCompilation's text, these are typed events read through a public API, so the
// observation works the same on every OS and JVM build that has JFR.
//
// Tiered compilation levels (src/hotspot/share/compiler/compilationPolicy.cpp): 0 interpreter,
// 1-3 C1 (1 = no profiling, 2 = limited, 3 = full profiling), 4 = C2. A hot method normally climbs
// 0 -> 3 -> 4. OSR ("on-stack replacement") compiles a loop that is already running.
//
// What this class does NOT promise: which levels appear, in what order, how fast. That depends on
// the JVM build (GraalVM replaces C2 with the Graal compiler), the CPU count and timing. It reports
// what happened; callers must not assert a particular tier path.
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordingStream;

public final class JitWatch {

  /** One finished compilation of the watched method. */
  public record Compilation(
      long startNanosSinceEpoch, int level, boolean osr, String compiler, int compileId) {}

  /** One deoptimization of the watched method. */
  public record Deopt(String reason, String action, String instruction) {}

  /** What happened to the watched method. */
  public record Report(List<Compilation> compilations, List<Deopt> deopts, long workResult) {}

  /** The method under observation: a loop that gets hot quickly. */
  static final class Hot {
    static long work(int n) {
      long acc = 0;
      for (int i = 0; i < n; i++) acc += (i ^ (acc >>> 3)) * 31L;
      return acc;
    }
  }

  private static boolean isHot(RecordedMethod m) {
    return m != null
        && m.getType().getName().endsWith("JitWatch$Hot")
        && m.getName().equals("work");
  }

  /**
   * Calls {@code Hot.work} in rounds until a compilation of it has been recorded or {@code timeout}
   * elapses, then returns everything recorded for it. The wait is on the observed event, not on a
   * fixed sleep, so a slow machine takes longer rather than failing spuriously.
   */
  public static Report observe(Duration timeout) throws InterruptedException {
    List<Compilation> compilations = new CopyOnWriteArrayList<>();
    List<Deopt> deopts = new CopyOnWriteArrayList<>();
    long result = 0;
    try (var rs = new RecordingStream()) {
      rs.enable("jdk.Compilation").withThreshold(Duration.ZERO);
      rs.enable("jdk.Deoptimization");
      rs.onEvent("jdk.Compilation", e -> record(e, compilations));
      rs.onEvent("jdk.Deoptimization", e -> record(e, deopts));
      rs.startAsync();

      long deadline = System.nanoTime() + timeout.toNanos();
      while (compilations.isEmpty() && System.nanoTime() < deadline) {
        for (int round = 0; round < 50; round++) result += Hot.work(20_000);
        Thread.sleep(50); // let the compile queue drain and the stream deliver
      }
      // A final, brief wait so a C2 compile that follows the first C1 one can also be reported.
      Thread.sleep(500);
      rs.stop();
    }
    List<Compilation> sorted = new ArrayList<>(compilations);
    sorted.sort(Comparator.comparingLong(Compilation::startNanosSinceEpoch));
    return new Report(sorted, List.copyOf(deopts), result);
  }

  private static void record(RecordedEvent e, List<Compilation> out) {
    if (!isHot(e.getValue("method"))) return;
    out.add(
        new Compilation(
            e.getStartTime().getEpochSecond() * 1_000_000_000L + e.getStartTime().getNano(),
            e.getInt("compileLevel"),
            e.getBoolean("isOsr"),
            e.getString("compiler"),
            e.getInt("compileId")));
  }

  @SuppressWarnings("unchecked")
  private static void record(RecordedEvent e, Object out) {
    if (!isHot(e.getValue("method"))) return;
    ((List<Deopt>) out)
        .add(new Deopt(e.getString("reason"), e.getString("action"), e.getString("instruction")));
  }

  public static void main(String[] args) throws InterruptedException {
    Report r = observe(Duration.ofSeconds(20));
    System.out.printf(
        Locale.ROOT, "JitWatch.Hot.work: %d compilation(s)%n", r.compilations().size());
    for (Compilation c : r.compilations()) {
      System.out.printf(
          Locale.ROOT,
          "  compile #%d  level %d  %s  compiler=%s%n",
          c.compileId(),
          c.level(),
          c.osr() ? "OSR " : "normal",
          c.compiler());
    }
    System.out.printf(Locale.ROOT, "deoptimizations: %d%n", r.deopts().size());
    for (Deopt d : r.deopts()) {
      System.out.printf(
          Locale.ROOT, "  reason=%s action=%s at %s%n", d.reason(), d.action(), d.instruction());
    }
  }
}
