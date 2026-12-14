package dev.sevenrungs.productionjvm;

// "What would this JVM do in a container with N CPUs and M bytes of memory?" - answered on any OS
// by telling HotSpot the numbers directly instead of asking a kernel to enforce them.
//
// In a real container HotSpot reads the cgroup limits and feeds them to the same ergonomics code
// that -XX:ActiveProcessorCount and -XX:MaxRAM feed (src/hotspot/share/runtime/os.cpp
// active_processor_count(); arguments.cpp / MaxRAM for the default max heap). So a child JVM
// started with those two flags makes the same CPU-count and heap-size decisions a container would.
//
// What this does NOT reproduce: the kernel itself. There is no CFS quota, so nothing is throttled
// (see CpuStatParser for the recorded real-kernel numbers), and the "server-class machine" memory
// test that picks Serial vs G1 reads physical memory, which MaxRAM does not override (see
// GcSelectionModel, which models that rule explicitly).
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public record ContainerProfile(int cpus, long memoryBytes) {

  public ContainerProfile {
    if (cpus < 1) throw new IllegalArgumentException("cpus must be >= 1: " + cpus);
    if (memoryBytes < 1) throw new IllegalArgumentException("memoryBytes must be >= 1");
  }

  /** The two JVM flags that make a child JVM believe it lives in this container. */
  public List<String> jvmFlags() {
    return List.of("-XX:ActiveProcessorCount=" + cpus, "-XX:MaxRAM=" + memoryBytes);
  }

  /** Starts a child JVM (the one running this code) confined to this profile; stderr merged. */
  public Process startJava(List<String> javaArgs) throws IOException {
    List<String> command = new ArrayList<>();
    command.add(Path.of(System.getProperty("java.home"), "bin", "java").toString());
    command.addAll(jvmFlags());
    command.addAll(javaArgs);
    return new ProcessBuilder(command).redirectErrorStream(true).start();
  }

  /** Runs a child JVM to completion and returns its exit code and captured output. */
  public ProcessResult runJava(List<String> javaArgs) throws IOException, InterruptedException {
    Process process = startJava(javaArgs);
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    return new ProcessResult(process.waitFor(), output);
  }

  public record ProcessResult(int exitCode, String output) {}
}
