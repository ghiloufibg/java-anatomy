package dev.sevenrungs.productionjvm;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The CPU-quota-throttling lesson as recorded evidence. The v1 text is the real run from this
 * phase's README (a 0.2-CPU quota, four threads spinning for 3 s, on a Linux host with cgroup v1);
 * its throttled_time was recorded as 11.038 s. The v2 text only demonstrates the other grammar
 * (microsecond field name) and is a format fixture, not a recorded measurement.
 */
class CpuStatParserTest {

  private static final String RECORDED_V1_THROTTLED_RUN =
      """
      nr_periods 34
      nr_throttled 33
      throttled_time 11038000000
      """;

  private static final String V2_FORMAT_FIXTURE =
      """
      usage_usec 100
      user_usec 60
      system_usec 40
      nr_periods 10
      nr_throttled 4
      throttled_usec 2500
      """;

  @Test
  void parsesTheRecordedRealKernelRun() {
    var stat = CpuStatParser.parse(RECORDED_V1_THROTTLED_RUN);
    assertEquals(34, stat.nrPeriods());
    assertEquals(33, stat.nrThrottled());
    assertEquals(11_038_000_000L, stat.throttledTimeNanos());
    // The trap, in one number: 33 of 34 accounting periods ran out of quota.
    assertEquals(33.0 / 34.0, stat.throttledFraction(), 1e-9);
  }

  @Test
  void normalisesTheCgroupV2GrammarToNanoseconds() {
    var stat = CpuStatParser.parse(V2_FORMAT_FIXTURE);
    assertEquals(10, stat.nrPeriods());
    assertEquals(4, stat.nrThrottled());
    assertEquals(2_500_000L, stat.throttledTimeNanos());
  }

  @Test
  void emptyInputMeansNoThrottling() {
    assertEquals(0.0, CpuStatParser.parse("").throttledFraction());
  }
}
