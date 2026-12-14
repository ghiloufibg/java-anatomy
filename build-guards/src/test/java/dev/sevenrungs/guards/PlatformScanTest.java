package dev.sevenrungs.guards;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Proves the guard itself detects what it claims to, so a green scan means something. */
class PlatformScanTest {

  private static List<String> ids(String line, List<PlatformScan.Rule> rules) {
    return PlatformScan.scan("x", List.of(line), rules).stream()
        .map(PlatformScan.Violation::ruleId)
        .toList();
  }

  @Test
  void flagsEachBannedSourceConstruct() {
    var r = PlatformScan.SOURCE_RULES;
    assertEquals(List.of("os-path"), ids("Path.of(\"/dev/shm/ring.bin\")", r));
    assertEquals(List.of("native-lib"), ids("libraryLookup(\"libz.so.1\", a)", r));
    assertEquals(List.of("shell"), ids("new ProcessBuilder(\"bash\", \"-c\", s)", r));
    assertTrue(ids("<executable>sh</executable>", r).contains("shell"));
    assertTrue(ids("gcc -shared", r).contains("c-toolchain"));
    assertEquals(List.of("host-branch"), ids("System.getProperty(\"os.name\")", r));
    assertEquals(List.of("native-load"), ids("System.load(p);", r));
    assertEquals(List.of("skip"), ids("assumeTrue(x);", r));
    assertEquals(List.of("path-java"), ids("<executable>java</executable>", r));
  }

  @Test
  void flagsLocaleAndCharsetDependentCalls() {
    var r = PlatformScan.SOURCE_RULES;
    assertEquals(List.of("locale-format"), ids("System.out.printf(\"%.2f%n\", x);", r));
    assertEquals(List.of("locale-format"), ids("String s = String.format(\"%d\", n);", r));
    // a call split across lines is still caught
    assertEquals(
        1, PlatformScan.scan("x", List.of("System.out.printf(", "    \"%.1f\", x);"), r).size());
    assertEquals(
        List.of("default-charset"), ids("new String(process.getInputStream().readAllBytes())", r));
    assertEquals(List.of("default-charset"), ids("byte[] b = text.getBytes();", r));
  }

  @Test
  void flagsFormattedBecauseItHasNoLocaleOverload() {
    var r = PlatformScan.SOURCE_RULES;
    // the '%' is in the receiver, before the call: the printf/format rule cannot see it
    assertEquals(List.of("formatted-no-locale"), ids("return \"%.1f MB\".formatted(x);", r));
    assertEquals(List.of("formatted-no-locale"), ids("  .formatted(a, b)", r));
    assertTrue(ids("String.format(Locale.ROOT, \"%.1f MB\", x)", r).isEmpty());
  }

  @Test
  void acceptsExplicitLocaleCharsetAndTheExemptionMarker() {
    var r = PlatformScan.SOURCE_RULES;
    assertTrue(ids("System.out.printf(Locale.ROOT, \"%.2f%n\", x);", r).isEmpty());
    assertTrue(
        PlatformScan.scan("x", List.of("System.out.printf(", "    Locale.ROOT, \"%.1f\", x);"), r)
            .isEmpty());
    assertTrue(ids("new String(bytes, StandardCharsets.UTF_8)", r).isEmpty());
    // the copy constructor with a literal has no charset involved
    assertTrue(ids("new String(\"literal\")", r).isEmpty());
    assertTrue(
        ids("new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8)", r).isEmpty());
    assertTrue(ids("snprintf(buf, n, fmt)", r).isEmpty()); // a C function name, not Java's printf
    assertTrue(ids("return t.getBytes(); // platform-ok: not a String", r).isEmpty());
  }

  @Test
  void leavesPortableCodeAlone() {
    var r = PlatformScan.SOURCE_RULES;
    assertTrue(ids("Path.of(System.getProperty(\"java.home\"), \"bin\", \"java\")", r).isEmpty());
    assertTrue(ids("Files.createTempFile(\"ring-\", \".bin\")", r).isEmpty());
    assertTrue(ids("<executable>${java.home}/bin/java</executable>", r).isEmpty());
  }

  @Test
  void flagsPosixOnlyDocCommands() {
    var r = PlatformScan.DOC_RULES;
    assertEquals(List.of("doc-posix-path"), ids("  -Xlog:file=/tmp/g1.log", r));
    assertEquals(List.of("doc-shell-subst"), ids("run $(find x)", r));
    assertEquals(List.of("doc-continuation"), ids("java -Xmx32m \\", r));
    assertTrue(ids("mvnw -q -pl jvm-internals exec:exec@loader-identity", r).isEmpty());
  }
}
