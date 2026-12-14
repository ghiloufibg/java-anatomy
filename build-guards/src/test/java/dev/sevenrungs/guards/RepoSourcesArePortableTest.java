package dev.sevenrungs.guards;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Scans every other module's sources, poms and READMEs. Runs identically on every OS. */
class RepoSourcesArePortableTest {

  private static Path repoRoot() throws IOException {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null) {
      Path pom = dir.resolve("pom.xml");
      if (Files.exists(pom)
          && Files.readString(pom, StandardCharsets.UTF_8)
              .contains("<artifactId>seven-rungs-parent</artifactId>")
          && Files.isDirectory(dir.resolve("build-guards"))) {
        return dir;
      }
      dir = dir.getParent();
    }
    throw new IllegalStateException("repo root (seven-rungs-parent pom) not found");
  }

  private static boolean inScope(Path root, Path p) {
    Path rel = root.relativize(p);
    if (rel.getNameCount() < 2) return rel.getFileName().toString().equals("README.md");
    String first = rel.getName(0).toString();
    if (first.equals("build-guards") || first.equals("claudedocs") || first.startsWith(".")) {
      return false;
    }
    for (Path part : rel) {
      if (part.toString().equals("target")) return false;
    }
    return true;
  }

  private static List<PlatformScan.Violation> scanAll() throws IOException {
    Path root = repoRoot();
    List<PlatformScan.Violation> all = new ArrayList<>();
    List<Path> files;
    try (Stream<Path> walk = Files.walk(root)) {
      files = walk.filter(Files::isRegularFile).filter(f -> inScope(root, f)).toList();
    }
    for (Path p : files) {
      String name = p.getFileName().toString();
      boolean source = name.endsWith(".java") || name.equals("pom.xml");
      boolean doc = name.equals("README.md");
      String rel = root.relativize(p).toString().replace('\\', '/');
      if (name.endsWith(".c") || name.endsWith(".h")) {
        all.add(new PlatformScan.Violation(rel, 1, "c-source", "C source needs a toolchain"));
      }
      if (!source && !doc) continue;
      List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
      all.addAll(
          PlatformScan.scan(
              rel, lines, source ? PlatformScan.SOURCE_RULES : PlatformScan.DOC_RULES));
    }
    return all;
  }

  @Test
  void noPlatformDependentCodeAnywhere() throws IOException {
    List<PlatformScan.Violation> violations = scanAll();
    assertTrue(
        violations.isEmpty(),
        violations.size()
            + " platform-dependent construct(s):\n"
            + String.join("\n", violations.stream().map(Object::toString).toList()));
  }
}
