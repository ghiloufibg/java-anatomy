package dev.sevenrungs.nativeinterop.bench;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

import org.junit.jupiter.api.Test;

/**
 * Correctness only (no JMH harness): all three copy paths must produce byte-identical results, so a
 * benchmark number is never a number for a path that quietly does something different.
 */
class BoundaryCopiersTest {

  private final BoundaryCopiers copiers = new BoundaryCopiers();

  private static byte[] payload(int n) {
    byte[] b = new byte[n];
    for (int i = 0; i < n; i++) b[i] = (byte) (i * 31 + 7);
    return b;
  }

  @Test
  void allThreePathsAgreeOnArbitraryBytes() {
    byte[] src = payload(4096);
    assertArrayEquals(src, copiers.viaArrayCopy(src));
    assertArrayEquals(src, copiers.viaOffHeapCopy(src));
    assertArrayEquals(src, copiers.viaCriticalHeap(src));
  }

  @Test
  void allThreePathsAgreeOnEmptyInput() {
    byte[] src = new byte[0];
    assertArrayEquals(src, copiers.viaOffHeapCopy(src));
    assertArrayEquals(src, copiers.viaCriticalHeap(src));
  }

  @Test
  void criticalPathDoesNotAliasTheSource() {
    byte[] src = payload(64);
    byte[] copy = copiers.viaCriticalHeap(src);
    copy[0] ^= 0x55;
    assertArrayEquals(payload(64), src);
  }
}
