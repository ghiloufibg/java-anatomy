package dev.sevenrungs.testkit;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Starts child JVMs from the JDK that is running the tests ({@code java.home}), which is the only
 * portable choice: {@code PATH} may name a different JDK, or none.
 */
public final class ForkedJvm {

  /** A finished child: exit code and merged stdout+stderr. */
  public record Result(int exitCode, String output) {
    /**
     * The last non-blank line, which skips launcher banners such as "Picked up JAVA_TOOL_OPTIONS".
     */
    public String lastLine() {
      String[] lines = output.strip().split("\\R");
      return lines[lines.length - 1];
    }
  }

  private ForkedJvm() {}

  /** Absolute path of this JVM's launcher. */
  public static String javaBinary() {
    return Path.of(System.getProperty("java.home"), "bin", "java").toString();
  }

  /**
   * Starts a child with stderr merged into stdout. {@code args} are everything after {@code java}.
   */
  public static Process start(List<String> args) throws IOException {
    List<String> command = new ArrayList<>();
    command.add(javaBinary());
    command.addAll(args);
    return new ProcessBuilder(command).redirectErrorStream(true).start();
  }

  /** Same, with the arguments given inline. */
  public static Process start(String... args) throws IOException {
    return start(List.of(args));
  }

  /**
   * Runs a child to completion. Output is drained on a separate thread, so the timeout is honoured
   * even if the child never exits or never closes its output; on timeout the child is killed and an
   * exception carries whatever it had printed.
   */
  public static Result run(Duration timeout, List<String> args)
      throws IOException, InterruptedException {
    Process process = start(args);
    return await(process, timeout);
  }

  public static Result run(Duration timeout, String... args)
      throws IOException, InterruptedException {
    return run(timeout, List.of(args));
  }

  /** Waits for an already started child (see {@link #start}) and collects its output. */
  public static Result await(Process process, Duration timeout) throws InterruptedException {
    StringBuilder out = new StringBuilder();
    Thread reader = Thread.ofVirtual().start(() -> drain(process.getInputStream(), out));
    boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
    if (!finished) {
      process.destroyForcibly();
      process.waitFor(10, TimeUnit.SECONDS);
      reader.join(2_000);
      throw new IllegalStateException(
          "child JVM did not finish within " + timeout + "; output so far:\n" + snapshot(out));
    }
    reader.join(10_000);
    return new Result(process.exitValue(), snapshot(out));
  }

  private static void drain(InputStream in, StringBuilder out) {
    try {
      byte[] buf = new byte[8192];
      int n;
      while ((n = in.read(buf)) != -1) {
        synchronized (out) {
          out.append(new String(buf, 0, n, StandardCharsets.UTF_8));
        }
      }
    } catch (IOException ignored) {
      // the stream closes when the child is killed; whatever was read is still reported
    }
  }

  private static String snapshot(StringBuilder out) {
    synchronized (out) {
      return out.toString();
    }
  }
}
