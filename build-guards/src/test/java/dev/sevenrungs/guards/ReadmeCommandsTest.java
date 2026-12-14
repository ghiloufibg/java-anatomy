package dev.sevenrungs.guards;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Checks, statically, that the commands the READMEs and docs tell you to run can work: the module
 * named by {@code -pl} exists, the class named by {@code -Dexec.mainClass} has a source file in
 * that module, and an {@code exec:exec@id} names an execution declared in that module's pom. (It
 * does not run them - that would take minutes - but a renamed class or module now fails the build
 * instead of leaving a command that quietly does nothing.)
 */
class ReadmeCommandsTest {

  private static final Pattern PL = Pattern.compile("-pl\\s+([\\w,.-]+)");
  private static final Pattern MAIN = Pattern.compile("-Dexec\\.mainClass=([\\w.$]+)");
  private static final Pattern EXECUTION = Pattern.compile("exec:exec@([\\w-]+)");

  /** Problems found in one block of text. */
  static List<String> problems(Path root, String where, String text) throws IOException {
    List<String> out = new ArrayList<>();
    for (String line : text.split("\\R")) {
      Matcher pl = PL.matcher(line);
      if (!pl.find() || !line.contains("mvn")) continue;
      List<String> modules = List.of(pl.group(1).split(","));
      for (String m : modules) {
        if (!Files.isRegularFile(root.resolve(m).resolve("pom.xml"))) {
          out.add(where + ": module '" + m + "' does not exist: " + line.strip());
        }
      }
      Matcher main = MAIN.matcher(line);
      if (main.find() && modules.size() == 1) {
        String relative = main.group(1).replace('.', '/') + ".java";
        Path src = root.resolve(modules.get(0)).resolve("src/main/java").resolve(relative);
        if (!Files.isRegularFile(src)) {
          out.add(where + ": no source for " + main.group(1) + " in " + modules.get(0));
        }
      }
      Matcher exec = EXECUTION.matcher(line);
      if (exec.find() && modules.size() == 1) {
        Path pom = root.resolve(modules.get(0)).resolve("pom.xml");
        if (Files.isRegularFile(pom)
            && !Files.readString(pom, StandardCharsets.UTF_8)
                .contains("<id>" + exec.group(1) + "</id>")) {
          out.add(
              where
                  + ": "
                  + modules.get(0)
                  + "/pom.xml declares no execution '"
                  + exec.group(1)
                  + "'");
        }
      }
    }
    return out;
  }

  private static Path repoRoot() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null) {
      if (Files.isDirectory(dir.resolve("docs"))
          && Files.isDirectory(dir.resolve("build-guards"))) {
        return dir;
      }
      dir = dir.getParent();
    }
    throw new IllegalStateException("repo root not found");
  }

  @Test
  void everyDocumentedMavenCommandPointsAtSomethingThatExists() throws IOException {
    Path root = repoRoot();
    List<Path> markdown;
    try (Stream<Path> walk = Files.walk(root)) {
      markdown =
          walk.filter(p -> p.toString().endsWith(".md"))
              .filter(
                  p -> {
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    return !rel.startsWith("claudedocs/")
                        && !rel.contains("/target/")
                        && !rel.startsWith(".");
                  })
              .toList();
    }
    List<String> all = new ArrayList<>();
    int commands = 0;
    for (Path md : markdown) {
      String text = Files.readString(md, StandardCharsets.UTF_8);
      commands += (int) text.lines().filter(l -> l.contains("mvn") && l.contains("-pl")).count();
      all.addAll(problems(root, root.relativize(md).toString().replace('\\', '/'), text));
    }
    assertTrue(commands > 20, "expected to find the documented commands, found " + commands);
    assertTrue(all.isEmpty(), "broken documented commands:\n" + String.join("\n", all));
  }

  @Test
  void theCheckItselfCatchesEachKindOfBrokenCommand() throws IOException {
    Path root = repoRoot();
    assertEquals(
        List.of(), problems(root, "x", "mvn -q -pl jvm-internals compile exec:exec@gc-g1"));
    assertEquals(1, problems(root, "x", "mvn -q -pl no-such-module test").size(), "missing module");
    assertEquals(
        1,
        problems(root, "x", "mvn -q -pl jvm-internals exec:exec -Dexec.mainClass=dev.nope.Missing")
            .size(),
        "missing class");
    assertEquals(
        1,
        problems(root, "x", "mvn -q -pl jvm-internals exec:exec@no-such-id").size(),
        "missing id");
  }
}
