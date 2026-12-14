package dev.sevenrungs.nativeinterop;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.sevenrungs.testkit.ForkedJvm;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class MappedRingTest {

  private Path ringFile;

  @AfterEach
  void cleanup() throws IOException {
    if (ringFile != null) Files.deleteIfExists(ringFile);
  }

  @Test
  @Timeout(30)
  void producerAndConsumerAgreeOnTheSumInOneProcess() throws Exception {
    ringFile = Files.createTempFile("ring-inproc-", ".bin");
    long count = 1000; // small: this test only proves the protocol, not throughput

    try (Arena arena = Arena.ofShared()) {
      MemorySegment ring = MappedRing.mapRing(ringFile, arena);
      Thread producer = new Thread(() -> MappedRing.produce(ring, count));
      long[] result = new long[1];
      Thread consumer = new Thread(() -> result[0] = MappedRing.consume(ring, count));

      consumer.start();
      producer.start();
      producer.join();
      consumer.join();

      assertEquals(count * (count + 1) / 2, result[0]);
    }
  }

  @Test
  @Timeout(60)
  void producerAndConsumerAgreeAcrossTwoRealProcesses() throws Exception {
    // The guru point of this rung: two independent JVM processes, not two threads, so the
    // release/acquire VarHandle access modes are the only thing keeping their views of the mapped
    // file consistent - no shared Java heap, no monitors, nothing the JLS itself governs.
    ringFile = Files.createTempFile("ring-xproc-", ".bin");

    Process producer = startRingProcess("produce");
    Process consumer = startRingProcess("consume");

    var consumerResult = ForkedJvm.await(consumer, Duration.ofSeconds(45));
    var producerResult = ForkedJvm.await(producer, Duration.ofSeconds(45));
    assertEquals(0, consumerResult.exitCode(), "consumer: " + consumerResult.output());
    assertEquals(0, producerResult.exitCode(), "producer: " + producerResult.output());

    // A JVM launcher may prepend banners (e.g. "Picked up JAVA_TOOL_OPTIONS: ...") to stdout;
    // MappedRing.main itself only ever prints the one line consume() produces, so compare the last
    // line rather than the whole captured output.
    assertEquals(
        String.valueOf(MappedRing.COUNT * (MappedRing.COUNT + 1) / 2), consumerResult.lastLine());
  }

  private Process startRingProcess(String mode) throws IOException {
    return ForkedJvm.start(
        "--enable-native-access=ALL-UNNAMED",
        "-cp",
        System.getProperty("java.class.path"),
        "dev.sevenrungs.nativeinterop.MappedRing",
        mode,
        ringFile.toString());
  }
}
