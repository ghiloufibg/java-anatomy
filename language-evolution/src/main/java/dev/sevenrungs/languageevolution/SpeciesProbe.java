package dev.sevenrungs.languageevolution;

// What SIMD width does THIS machine give the Vector API? SPECIES_PREFERRED is "the widest shape the
// hardware and this JVM build handle well" for an element type, so it differs by CPU (a 16-lane
// float species on an AVX-512 machine, 8 on AVX2, 4 on 128-bit NEON/SSE) and by JVM build (a JVM
// that cannot intrinsify the API falls back to a Java implementation but still reports a species).
//
// This is the repo's rule for hardware-dependent facts in action: the width is PRINTED with the
// host's identity so a benchmark number can be read in context, and tests assert only invariants -
// a power of two, a whole number of lanes, agreement between the species and the element size.
import java.util.Locale;
import jdk.incubator.vector.ByteVector;
import jdk.incubator.vector.DoubleVector;
import jdk.incubator.vector.FloatVector;
import jdk.incubator.vector.IntVector;
import jdk.incubator.vector.VectorSpecies;

public final class SpeciesProbe {

  /** One element type's preferred species. */
  public record Width(String elementType, int bits, int lanes) {}

  private SpeciesProbe() {}

  private static Width of(String name, VectorSpecies<?> s) {
    return new Width(name, s.vectorBitSize(), s.length());
  }

  public static java.util.List<Width> preferred() {
    return java.util.List.of(
        of("byte", ByteVector.SPECIES_PREFERRED),
        of("int", IntVector.SPECIES_PREFERRED),
        of("float", FloatVector.SPECIES_PREFERRED),
        of("double", DoubleVector.SPECIES_PREFERRED));
  }

  public static void main(String[] args) {
    System.out.printf(
        Locale.ROOT,
        "host: %s / %s, %d logical processors, JVM %s %s%n",
        System.getProperty("os.name"), // platform-ok: printed for context, never branched on
        System.getProperty("os.arch"), // platform-ok: printed for context, never branched on
        Runtime.getRuntime().availableProcessors(),
        System.getProperty("java.vm.name"),
        System.getProperty("java.version"));
    for (Width w : preferred()) {
      System.out.printf(
          Locale.ROOT,
          "%-6s preferred species: %3d bits = %2d lanes%n",
          w.elementType(),
          w.bits(),
          w.lanes());
    }
  }
}
