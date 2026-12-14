package dev.sevenrungs.nativeinterop.exercise;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/**
 * Correctness of the bound C-runtime calls, plus the exercise's three required safety checks:
 * use-after-close, out-of-bounds access, and cross-thread access to a confined arena must each fail
 * as a Java exception, never a crash. Runs against whatever C runtime the host OS provides.
 */
class CRuntimeTest {

  private static final int ERANGE = 34; // glibc, macOS libc and Windows UCRT agree

  @Test
  void parsesNumbersAndReportsHowMuchInputWasConsumedThroughTheOutPointer() {
    try (CRuntime c = CRuntime.open()) {
      assertEquals(new CRuntime.Parsed(12345, 5), c.parseLong("12345", 10));
      assertEquals(new CRuntime.Parsed(42, 4), c.parseLong("  42abc", 10)); // stops at 'a'
      assertEquals(new CRuntime.Parsed(255, 2), c.parseLong("ff", 16));
    }
  }

  @Test
  void outOfRangeInputSurfacesTheRealErrnoAsATypedException() {
    try (CRuntime c = CRuntime.open()) {
      var ex =
          assertThrows(
              CRuntime.NativeCallException.class, () -> c.parseLong("99999999999999999999", 10));
      assertEquals(ERANGE, ex.errno());
      assertTrue(ex.getMessage().contains("errno=" + ERANGE));
    }
  }

  @Test
  void variadicSnprintfFormatsIntoNativeMemory() {
    try (CRuntime c = CRuntime.open()) {
      assertEquals("-9007199254740993", c.formatLong(-9_007_199_254_740_993L));
      assertEquals("0", c.formatLong(0));
    }
  }

  @Test
  void roundTripsArbitraryBytes() {
    byte[] original = "Hello, Panama! é中".getBytes(StandardCharsets.UTF_8);
    try (CRuntime c = CRuntime.open()) {
      assertArrayEquals(original, c.roundTrip(original));
    }
  }

  @Test
  void roundTripsEmptyInput() {
    try (CRuntime c = CRuntime.open()) {
      assertArrayEquals(new byte[0], c.roundTrip(new byte[0]));
    }
  }

  @Test
  void scratchSegmentIsUnusableAfterTheBindingIsClosed() {
    CRuntime c = CRuntime.open();
    MemorySegment scratch = c.allocateScratch(64);
    c.close();

    assertThrows(
        IllegalStateException.class, () -> scratch.set(ValueLayout.JAVA_BYTE, 0, (byte) 1));
  }

  @Test
  void outOfBoundsAccessIsCaughtNotCrashed() {
    try (CRuntime c = CRuntime.open()) {
      MemorySegment scratch = c.allocateScratch(16);
      assertThrows(
          IndexOutOfBoundsException.class,
          () -> scratch.set(ValueLayout.JAVA_BYTE, 16, (byte) 1)); // one past the end
    }
  }

  @Test
  void crossThreadAccessToAConfinedArenaIsRejected() throws InterruptedException {
    try (CRuntime c = CRuntime.open()) {
      MemorySegment scratch = c.allocateScratch(8);
      AtomicReference<Throwable> caught = new AtomicReference<>();
      Thread other =
          new Thread(
              () -> {
                try {
                  scratch.set(ValueLayout.JAVA_BYTE, 0, (byte) 1);
                } catch (Throwable t) {
                  caught.set(t);
                }
              });
      other.start();
      other.join();

      assertTrue(
          caught.get() instanceof WrongThreadException,
          "expected WrongThreadException, got " + caught.get());
    }
  }
}
