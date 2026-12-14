package dev.sevenrungs.productionjvm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Container ergonomics without a container: child JVMs told their CPU/memory via {@link
 * ContainerProfile}, checked against {@link GcSelectionModel} and against what the JVM itself
 * reports. Runs identically on every OS - no cgroups, no root, no shell.
 */
class ContainerProfileTest {

  private static final long MB = 1024L * 1024;

  private static String probeOutput(ContainerProfile profile) throws Exception {
    var result =
        profile.runJava(
            List.of(
                "-cp",
                System.getProperty("java.class.path"),
                "dev.sevenrungs.productionjvm.ErgonomicsProbe"));
    assertEquals(0, result.exitCode(), "probe must exit cleanly; output: " + result.output());
    return result.output();
  }

  private static long maxMemoryBytes(String output) {
    return output
        .lines()
        .filter(l -> l.startsWith("maxMemoryBytes="))
        .mapToLong(l -> Long.parseLong(l.substring("maxMemoryBytes=".length())))
        .findFirst()
        .orElseThrow();
  }

  @Test
  void oneCpuAndHalfGigabytePicksSerialAndQuartersTheHeap() throws Exception {
    String out = probeOutput(new ContainerProfile(1, 512 * MB));
    assertTrue(out.contains("processors=1"), out);
    assertTrue(out.contains("collectors=Copy,MarkSweepCompact"), "expected SerialGC beans: " + out);
    // maxMemory() reports the usable heap, a few percent under the 25%-of-memory flag value
    // (generational layout/alignment overhead), so check within a tolerance, not equality.
    long expected = GcSelectionModel.predict(1, 512 * MB).maxHeapBytes();
    long actual = maxMemoryBytes(out);
    assertTrue(
        actual > expected * 0.9 && actual <= expected, "expected ~" + expected + ": " + actual);
  }

  @Test
  void twoCpusAndTwoGigabytesPicksG1() throws Exception {
    String out = probeOutput(new ContainerProfile(2, 2048 * MB));
    assertTrue(out.contains("processors=2"), out);
    assertTrue(
        out.contains("G1 Young Generation") && out.contains("G1 Old Generation"),
        "expected G1 beans: " + out);
  }

  @Test
  void oneCpuWithPlentyOfMemoryStillPicksSerial() throws Exception {
    // The classic trap: memory is generous, but a single CPU is not "server class".
    String out = probeOutput(new ContainerProfile(1, 4096 * MB));
    assertTrue(out.contains("collectors=Copy,MarkSweepCompact"), "expected SerialGC: " + out);
  }

  @Test
  void modelAgreesWithTheRealJvmWhereTheEmulationCanReproduceTheInputs() {
    assertEquals("Serial", GcSelectionModel.predict(1, 512 * MB).collector());
    assertEquals("G1", GcSelectionModel.predict(2, 2048 * MB).collector());
    assertEquals("Serial", GcSelectionModel.predict(1, 4096 * MB).collector());
  }

  @Test
  void modelEncodesTheMemoryThresholdTheEmulationCannotReproduce() {
    // 4 CPUs but only 512 MB: below the ~1792 MB server-class floor => Serial in a real container.
    assertEquals("Serial", GcSelectionModel.predict(4, 512 * MB).collector());
    // The 2 GB boundary: exactly 2048 MB qualifies, 1791 MB does not.
    assertEquals("G1", GcSelectionModel.predict(2, 1792 * MB).collector());
    assertEquals("Serial", GcSelectionModel.predict(2, 1791 * MB).collector());
    assertEquals(512 * MB, GcSelectionModel.predict(2, 2048 * MB).maxHeapBytes());
  }
}
