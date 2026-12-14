package dev.sevenrungs.nativeinterop.bench;

// The cost of crossing the Java/native boundary, three ways (see BoundaryCopiers). Absolute
// numbers depend on the host CPU and JVM build and are only meaningful next to each other, on one
// machine, in one run - never compare them across machines.
// Run for real with the benchmarks jar (see README.md for a short profile).
import java.util.concurrent.TimeUnit;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@State(Scope.Thread)
@Fork(value = 1, jvmArgsAppend = "--enable-native-access=ALL-UNNAMED")
@Warmup(iterations = 3)
@Measurement(iterations = 5)
public class BoundaryBenchmarks {

  @Param({"4096", "65536"})
  int payloadSize;

  byte[] payload;
  BoundaryCopiers copiers;

  @Setup(Level.Trial)
  public void setup() {
    payload = new byte[payloadSize];
    for (int i = 0; i < payload.length; i++) payload[i] = (byte) i;
    copiers = new BoundaryCopiers();
  }

  @Benchmark
  public byte[] offHeapCopyInCopyOut() {
    return copiers.viaOffHeapCopy(payload);
  }

  @Benchmark
  public byte[] criticalHeapZeroCopy() {
    return copiers.viaCriticalHeap(payload);
  }

  @Benchmark
  public byte[] pureJavaArrayCopy() {
    return copiers.viaArrayCopy(payload);
  }
}
