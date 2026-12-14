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

/** Every relative link in docs/ must resolve, so a moved or renamed class fails the build. */
class DocsLinksTest {

  private static final Pattern LINK = Pattern.compile("\\[[^\\]]*\\]\\(([^)\\s]+)\\)");

  static List<String> brokenLinks(Path docsDir) throws IOException {
    List<Path> files;
    try (Stream<Path> walk = Files.walk(docsDir)) {
      files =
          walk.filter(p -> p.toString().endsWith(".md"))
              .filter(p -> !p.getFileName().toString().startsWith("_"))
              .toList();
    }
    List<String> broken = new ArrayList<>();
    for (Path file : files) {
      String text = Files.readString(file, StandardCharsets.UTF_8);
      Matcher m = LINK.matcher(text);
      while (m.find()) {
        String target = m.group(1);
        if (target.startsWith("http://") || target.startsWith("https://")) continue;
        int hash = target.indexOf('#');
        if (hash >= 0) target = target.substring(0, hash);
        if (target.isEmpty()) continue;
        if (!Files.exists(file.getParent().resolve(target).normalize())) {
          broken.add(docsDir.getParent().relativize(file) + " -> " + m.group(1));
        }
      }
    }
    return broken;
  }

  private static Path docsDir() {
    Path dir = Path.of("").toAbsolutePath();
    while (dir != null) {
      if (Files.isDirectory(dir.resolve("docs"))
          && Files.isDirectory(dir.resolve("build-guards"))) {
        return dir.resolve("docs");
      }
      dir = dir.getParent();
    }
    throw new IllegalStateException("docs/ not found above " + Path.of("").toAbsolutePath());
  }

  @Test
  void everyRelativeLinkInDocsResolves() throws IOException {
    List<String> broken = brokenLinks(docsDir());
    assertTrue(broken.isEmpty(), "broken doc links:\n" + String.join("\n", broken));
  }

  @Test
  void theCheckItselfDetectsABrokenLink() throws IOException {
    Path tmp = Files.createTempDirectory("docs-links-");
    try {
      Path docs = Files.createDirectory(tmp.resolve("docs"));
      Files.writeString(
          docs.resolve("a.md"), "[ok](a.md) [gone](missing/Nope.java) [web](https://x.y)\n");
      assertEquals(
          List.of("docs" + docs.getFileSystem().getSeparator() + "a.md -> missing/Nope.java"),
          brokenLinks(docs));
    } finally {
      try (Stream<Path> walk = Files.walk(tmp)) {
        for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }
}
