package dev.sevenrungs.languageevolution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Invariants only: the width itself differs by CPU and is printed by {@code main}, not asserted.
 */
class SpeciesProbeTest {

  private static final Map<String, Integer> ELEMENT_BITS =
      Map.of("byte", 8, "int", 32, "float", 32, "double", 64);

  @Test
  void everyPreferredSpeciesIsAPowerOfTwoWideAndWholeLanes() {
    var all = SpeciesProbe.preferred();
    assertEquals(4, all.size());
    for (var w : all) {
      assertTrue(Integer.bitCount(w.bits()) == 1, "bit size must be a power of two: " + w);
      assertTrue(w.bits() >= 64 && w.bits() <= 512, "implausible vector width: " + w);
      assertEquals(
          w.bits(),
          w.lanes() * ELEMENT_BITS.get(w.elementType()),
          "lanes x element bits = width: " + w);
    }
  }

  @Test
  void floatSpeciesMatchesTheOneCosineActuallyUses() {
    var w =
        SpeciesProbe.preferred().stream()
            .filter(x -> x.elementType().equals("float"))
            .findFirst()
            .orElseThrow();
    assertEquals(Cosine.S.length(), w.lanes());
  }
}
