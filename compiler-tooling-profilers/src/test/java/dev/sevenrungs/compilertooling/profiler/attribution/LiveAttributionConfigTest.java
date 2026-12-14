package dev.sevenrungs.compilertooling.profiler.attribution;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.sevenrungs.jvminternals.footprint.JvmMemoryConfig;
import java.io.File;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Properties;
import org.junit.jupiter.api.Test;

/** Reading a target JVM's layout flags and classpath - no JVM attached. */
class LiveAttributionConfigTest {

  // the shape of `jcmd <pid> VM.flags -all` lines on JDK 25.0.1
  static String flags(String compact, String ccp, String oops, String alignment) {
    return String.format(
        Locale.ROOT,
        """
        [Global flags]
             int ObjectAlignmentInBytes                   = %s                              {product lp64_product} {default}
            bool UseCompactObjectHeaders                  = %s                          {product lp64_product} {default}
            bool UseCompressedClassPointers               = %s                           {product lp64_product} {default}
            bool UseCompressedOops                        = %s                           {product lp64_product} {ergonomic}
        """,
        alignment,
        compact,
        ccp,
        oops);
  }

  @Test
  void eachModeledFlagSetIsRecognized() {
    assertEquals(
        JvmMemoryConfig.DEFAULT, LiveAttribution.detectConfig(flags("false", "true", "true", "8")));
    assertEquals(
        JvmMemoryConfig.COMPACT_HEADERS,
        LiveAttribution.detectConfig(flags("true", "true", "true", "8")));
    assertEquals(
        JvmMemoryConfig.NO_COMPRESSED_CLASS_POINTERS,
        LiveAttribution.detectConfig(flags("false", "false", "true", "8")));
    assertEquals(
        JvmMemoryConfig.NO_COMPRESSED_OOPS,
        LiveAttribution.detectConfig(flags("false", "true", "false", "8")));
    assertEquals(
        JvmMemoryConfig.ALIGNMENT_16,
        LiveAttribution.detectConfig(flags("false", "true", "true", "16")));
  }

  @Test
  void combinationsTheEnumDoesntModelAreRefusedNotApproximated() {
    assertThrows(
        IllegalStateException.class,
        () -> LiveAttribution.detectConfig(flags("true", "true", "true", "16")));
    assertThrows(
        IllegalStateException.class,
        () -> LiveAttribution.detectConfig(flags("false", "true", "true", "32")));
    assertThrows(IllegalStateException.class, () -> LiveAttribution.detectConfig("no flags here"));
  }

  @Test
  void relativeClasspathEntriesResolveAgainstTheTargetsWorkingDirectory() {
    // Absolute paths are built from this machine's own filesystem root, so the test means the same
    // thing on every OS (a literal "/srv/app" is not absolute on Windows, which has drive letters).
    Path root = Path.of("").toAbsolutePath().getRoot();
    Path workingDir = root.resolve("srv").resolve("app");
    Path shared = root.resolve("opt").resolve("shared").resolve("dep.jar");

    var props = new Properties();
    props.setProperty("user.dir", workingDir.toString());
    props.setProperty("java.class.path", Path.of("lib", "app.jar") + File.pathSeparator + shared);
    assertEquals(
        workingDir.resolve("lib").resolve("app.jar") + File.pathSeparator + shared,
        LiveAttribution.classpathOf(props));
  }
}
