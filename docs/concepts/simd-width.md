# SIMD width is a property of the machine

**Phase:** 4 · **Runnable:** [`SpeciesProbe`](../../language-evolution/src/main/java/dev/sevenrungs/languageevolution/SpeciesProbe.java), [`Cosine`](../../language-evolution/src/main/java/dev/sevenrungs/languageevolution/Cosine.java)

1. **Mental model** — the Vector API lets you write lane-wise code once; the *number of lanes* per
   operation is chosen at run time from the CPU. Same source, 4, 8 or 16 floats per instruction.
2. **Where it lives** — JEP 508 (incubating in JDK 25); `jdk.incubator.vector.VectorSpecies`,
   `FloatVector.SPECIES_PREFERRED`.
3. **Observe it** — `mvn -q -pl language-evolution compile exec:exec -Dexec.mainClass=dev.sevenrungs.languageevolution.SpeciesProbe`.
   On the machine this was written on (Windows 10 / amd64, 12 logical processors): every element type
   reported a **256-bit** preferred species — 32 byte lanes, 8 int/float lanes, 4 double lanes. An
   older comment in `Cosine` records 16 float lanes from a different (AVX-512) machine: both are
   right, for their machines.
4. **Break it** — a benchmark number without the width beside it is uninterpretable: the same
   speed-up claim means different things at 4 and 16 lanes.
5. **Version notes** — still incubating: needs `--add-modules jdk.incubator.vector`, wired into this
   module's exec and Surefire configuration.
6. **Pitfalls** — never hard-code a lane count; take it from the species. Tail elements that do not
   fill a vector need a scalar loop or a mask.
7. **Portability** — the *result* of a vector computation is specified and identical everywhere (up
   to floating-point association order); the *speed* is not. `SpeciesProbeTest` therefore asserts
   invariants only: a power-of-two width, lanes × element bits = width, and that it agrees with the
   species `Cosine` uses. The width itself is printed.
