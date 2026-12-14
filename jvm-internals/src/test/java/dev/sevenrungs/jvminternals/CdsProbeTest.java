package dev.sevenrungs.jvminternals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.sevenrungs.testkit.ForkedJvm;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class CdsProbeTest {

  private static final String CLASS = "dev.sevenrungs.jvminternals.CdsProbe";

  /** Packs this module's compiled classes into a jar: CDS archives jar classes only. */
  private static Path buildJar(Path dir) throws IOException {
    Path classes = Path.of("target", "classes");
    Path jar = dir.resolve("app.jar");
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
    try (OutputStream os = Files.newOutputStream(jar);
        JarOutputStream out = new JarOutputStream(os, manifest);
        Stream<Path> walk = Files.walk(classes)) {
      for (Path p : walk.filter(Files::isRegularFile).toList()) {
        out.putNextEntry(new JarEntry(classes.relativize(p).toString().replace('\\', '/')));
        Files.copy(p, out);
        out.closeEntry();
      }
    }
    return jar;
  }

  @Test
  @Timeout(180)
  void aDynamicArchiveServesApplicationClassesFromTheSharedFile() throws Exception {
    Path dir = Files.createTempDirectory("cds-");
    Path archive = dir.resolve("app.jsa");
    try {
      Path jar = buildJar(dir);

      var create =
          ForkedJvm.run(
              Duration.ofSeconds(90),
              "-XX:ArchiveClassesAtExit=" + archive,
              "-cp",
              jar.toString(),
              CLASS);
      assertEquals(0, create.exitCode(), create.output());
      assertTrue(
          Files.exists(archive) && Files.size(archive) > 0,
          "archive not written: " + create.output());

      var use =
          ForkedJvm.run(
              Duration.ofSeconds(90),
              "-XX:SharedArchiveFile=" + archive,
              "-Xlog:class+load",
              "-cp",
              jar.toString(),
              CLASS);
      assertEquals(0, use.exitCode(), use.output());
      String loadLine =
          use.output()
              .lines()
              .filter(l -> l.contains(" " + CLASS + " source:"))
              .findFirst()
              .orElseThrow();
      assertTrue(
          loadLine.contains("shared objects file"),
          "the application class should come from the archive: " + loadLine);
    } finally {
      try (Stream<Path> walk = Files.walk(dir)) {
        for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }

  @Test
  @Timeout(180)
  void aDirectoryClasspathIsNotArchivedSoTheClassLoadsTheSlowWay() throws Exception {
    Path dir = Files.createTempDirectory("cds-dir-");
    Path archive = dir.resolve("app.jsa");
    try {
      String classesDir = Path.of("target", "classes").toAbsolutePath().toString();
      ForkedJvm.run(
          Duration.ofSeconds(90), "-XX:ArchiveClassesAtExit=" + archive, "-cp", classesDir, CLASS);

      var use =
          ForkedJvm.run(
              Duration.ofSeconds(90),
              "-XX:SharedArchiveFile=" + archive,
              "-Xlog:class+load",
              "-cp",
              classesDir,
              CLASS);
      assertEquals(0, use.exitCode(), use.output());
      String loadLine =
          use.output()
              .lines()
              .filter(l -> l.contains(" " + CLASS + " source:"))
              .findFirst()
              .orElseThrow();
      assertTrue(
          !loadLine.contains("shared objects file"),
          "classes from a plain directory are 'Unsupported location' for CDS: " + loadLine);
    } finally {
      try (Stream<Path> walk = Files.walk(dir)) {
        for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p);
      }
    }
  }
}
