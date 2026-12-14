package dev.sevenrungs.productionjvm;

// Inspecting ANOTHER running JVM by process id, the way jcmd/jconsole do: the Attach API
// (com.sun.tools.attach, module jdk.attach) asks the target to start its local management agent,
// which exposes the standard platform MBeans over JMX. From there the same MXBean code used
// in-process (ThreadMXBean, RuntimeMXBean, MemoryMXBean...) works against the remote JVM.
// Attach is implemented per OS inside the JDK (signals/sockets on Unix, pipes on Windows); this
// code is identical everywhere.
import com.sun.tools.attach.VirtualMachine;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.RuntimeMXBean;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.management.remote.JMXConnector;
import javax.management.remote.JMXConnectorFactory;
import javax.management.remote.JMXServiceURL;

public final class AttachDiagnostics {

  /** A child JVM that just sleeps, so there is something to attach to. */
  public static final class IdleMain {
    public static void main(String[] args) throws InterruptedException {
      System.out.println("idle ready");
      Thread.sleep(120_000);
    }
  }

  /** What was learned about the other JVM. */
  public record RemoteFacts(
      String javaVersion, String markerProperty, List<String> inputArguments) {}

  private AttachDiagnostics() {}

  /** Starts a sleeping child JVM with {@code -Dmarker=<marker>} and waits until it is up. */
  public static Process startIdleChild(String marker) throws IOException {
    String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    Process child =
        new ProcessBuilder(
                javaBin,
                "-Dmarker=" + marker,
                "-cp",
                System.getProperty("java.class.path"),
                IdleMain.class.getName())
            .redirectErrorStream(true)
            .start();
    // Wait for the child's own "ready" line (the JVM may print launcher banners first).
    var reader =
        new java.io.BufferedReader(
            new java.io.InputStreamReader(
                child.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
    String line;
    while ((line = reader.readLine()) != null) {
      if (line.equals("idle ready")) return child;
    }
    child.destroyForcibly();
    throw new IOException("child JVM exited before becoming ready");
  }

  /** Attaches to {@code pid}, reads its system properties, then connects over JMX for its flags. */
  public static RemoteFacts inspect(long pid) throws Exception {
    VirtualMachine vm = VirtualMachine.attach(Long.toString(pid));
    try {
      var props = vm.getSystemProperties();
      String jmxUrl = vm.startLocalManagementAgent();
      try (JMXConnector connector = JMXConnectorFactory.connect(new JMXServiceURL(jmxUrl))) {
        RuntimeMXBean remote =
            ManagementFactory.newPlatformMXBeanProxy(
                connector.getMBeanServerConnection(),
                ManagementFactory.RUNTIME_MXBEAN_NAME,
                RuntimeMXBean.class);
        return new RemoteFacts(
            props.getProperty("java.version"),
            props.getProperty("marker"),
            new ArrayList<>(remote.getInputArguments()));
      }
    } finally {
      vm.detach();
    }
  }
}
