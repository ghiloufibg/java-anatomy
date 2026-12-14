package dev.sevenrungs.productionjvm;

// Parses the Linux CFS bandwidth controller's cpu.stat text - the "CPU-quota throttling trap"
// evidence. The kernel is not available on every OS, so this repo never reads the live file;
// instead the lesson is kept as a parser over RECORDED output (see CpuStatParserTest), which runs
// the same everywhere. Kernel source: kernel/sched/fair.c (CFS bandwidth), cgroup docs
// "cpu.stat". Two grammars exist:
//   cgroup v1: nr_periods / nr_throttled / throttled_time        (nanoseconds)
//   cgroup v2: nr_periods / nr_throttled / throttled_usec        (microseconds)
public final class CpuStatParser {

  /** Throttling counters, normalised to nanoseconds whichever cgroup version produced them. */
  public record CpuStat(long nrPeriods, long nrThrottled, long throttledTimeNanos) {
    /** Fraction of accounting periods in which the group ran out of quota (0.0 - 1.0). */
    public double throttledFraction() {
      return nrPeriods == 0 ? 0.0 : (double) nrThrottled / nrPeriods;
    }
  }

  private CpuStatParser() {}

  public static CpuStat parse(String text) {
    long nrPeriods = 0;
    long nrThrottled = 0;
    long throttledNanos = 0;
    for (String line : text.strip().split("\\R")) {
      String[] kv = line.strip().split("\\s+");
      if (kv.length != 2) continue;
      switch (kv[0]) {
        case "nr_periods" -> nrPeriods = Long.parseLong(kv[1]);
        case "nr_throttled" -> nrThrottled = Long.parseLong(kv[1]);
        case "throttled_time" -> throttledNanos = Long.parseLong(kv[1]);
        case "throttled_usec" -> throttledNanos = Long.parseLong(kv[1]) * 1_000L;
        default -> {}
      }
    }
    return new CpuStat(nrPeriods, nrThrottled, throttledNanos);
  }
}
