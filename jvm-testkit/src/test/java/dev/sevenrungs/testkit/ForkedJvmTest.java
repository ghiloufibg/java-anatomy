package dev.sevenrungs.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ForkedJvmTest {

  /** Child entry points, run in a real second JVM. */
  public static final class Child {
    public static void main(String[] args) throws Exception {
      switch (args[0]) {
        case "echo" -> System.out.println("hello " + args[1]);
        case "fail" -> {
          System.err.println("boom");
          System.exit(3);
        }
        case "hang" -> {
          System.out.println("started");
          Thread.sleep(600_000);
        }
        default -> throw new IllegalArgumentException(args[0]);
      }
    }
  }

  private static java.util.List<String> child(String... args) {
    var l = new java.util.ArrayList<String>();
    l.add("-cp");
    l.add(System.getProperty("java.class.path"));
    l.add(Child.class.getName());
    l.addAll(java.util.List.of(args));
    return l;
  }

  @Test
  @Timeout(60)
  void capturesOutputAndExitCode() throws Exception {
    var r = ForkedJvm.run(Duration.ofSeconds(30), child("echo", "world"));
    assertEquals(0, r.exitCode());
    assertEquals("hello world", r.lastLine(), "last line ignores any launcher banner");
  }

  @Test
  @Timeout(60)
  void mergesStderrAndReportsNonZeroExit() throws Exception {
    var r = ForkedJvm.run(Duration.ofSeconds(30), child("fail"));
    assertEquals(3, r.exitCode());
    assertTrue(r.output().contains("boom"), r.output());
  }

  @Test
  @Timeout(60)
  void aHungChildHitsTheTimeoutInsteadOfBlockingForever() {
    var e =
        assertThrows(
            IllegalStateException.class, () -> ForkedJvm.run(Duration.ofSeconds(5), child("hang")));
    assertTrue(e.getMessage().contains("started"), "output so far is attached: " + e.getMessage());
  }

  @Test
  void usesTheJdkRunningTheTestsNotPath() {
    assertTrue(ForkedJvm.javaBinary().startsWith(System.getProperty("java.home")));
  }
}
