package dev.sevenrungs.jvminternals.exercise;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the stop-the-world pauses out of a unified GC log for <em>any</em> of the collectors, after
 * detecting which collector wrote it. {@link GcLogParser} stays the G1-specific, richer parser
 * (concurrent cycles, heap curves); this class answers the question every collector shares: "how
 * long was the application stopped, and for what?".
 *
 * <p>The grammars were taken from real logs captured on this JDK (25.0.1):
 *
 * <ul>
 *   <li>G1, Serial, Parallel: {@code GC(0) Pause Young (Allocation Failure) 9M->2M(30M) 2.183ms}
 *       (Serial and Parallel use exactly G1's shape, so {@link GcLogParser} handles all three).
 *   <li>Generational ZGC: no sizes on the pause line, one line per phase, tagged with the
 *       generation: {@code GC(0) Y: Pause Mark Start (Major) 0.012ms}. The collection summary is a
 *       separate line in <em>seconds</em>: {@code GC(0) Major Collection (Warmup) 4M(12%)->14M(44%)
 *       0.007s}.
 *   <li>Shenandoah: {@code GC(0) Pause Init Mark (unload classes) 0.087ms}, no start line. (Taken
 *       from the earlier capture documented in the module README; this JDK build cannot run
 *       Shenandoah, so that grammar is covered by a recorded line, not a live run.)
 * </ul>
 */
public final class CollectorAwareGcLog {

  /** The collector named by the log's "Using ..." line. */
  public enum Collector {
    SERIAL,
    PARALLEL,
    G1,
    ZGC,
    SHENANDOAH,
    UNKNOWN
  }

  /** One stop-the-world pause. {@code detail} is the phase name or collection cause. */
  public record Pause(int gcId, String detail, double durationMillis) {}

  /** Result of reading one log. */
  public record Summary(Collector collector, List<Pause> pauses) {
    public double maxPauseMillis() {
      return pauses.stream().mapToDouble(Pause::durationMillis).max().orElse(0.0);
    }

    public double totalPauseMillis() {
      return pauses.stream().mapToDouble(Pause::durationMillis).sum();
    }
  }

  private static final Pattern USING = Pattern.compile("\\[gc\\s*\\]\\s+Using (.+?)\\s*$");

  // ZGC and Shenandoah: "GC(<id>) [Y: |O: ]Pause <phase> <duration>ms"
  private static final Pattern PHASE_PAUSE =
      Pattern.compile("GC\\((\\d+)\\) (?:[YO]: )?Pause (.+?) (\\d+(?:\\.\\d+)?)ms\\s*$");

  private CollectorAwareGcLog() {}

  public static Collector detect(List<String> lines) {
    for (String line : lines) {
      Matcher m = USING.matcher(line);
      if (!m.find()) continue;
      String name = m.group(1);
      if (name.startsWith("Serial")) return Collector.SERIAL;
      if (name.startsWith("Parallel")) return Collector.PARALLEL;
      if (name.startsWith("G1")) return Collector.G1;
      if (name.contains("Z Garbage Collector")) return Collector.ZGC;
      if (name.startsWith("Shenandoah")) return Collector.SHENANDOAH;
      return Collector.UNKNOWN;
    }
    return Collector.UNKNOWN;
  }

  public static Summary summarize(List<String> lines) {
    Collector collector = detect(lines);
    List<Pause> pauses = new ArrayList<>();
    switch (collector) {
      case SERIAL, PARALLEL, G1 -> {
        for (GcLogParser.PauseEvent p : new GcLogParser().parsePauses(lines)) {
          pauses.add(new Pause(p.gcId(), p.description(), p.durationMillis()));
        }
      }
      case ZGC, SHENANDOAH -> {
        for (String line : lines) {
          Matcher m = PHASE_PAUSE.matcher(line);
          if (m.find()) {
            pauses.add(
                new Pause(
                    Integer.parseInt(m.group(1)), m.group(2), Double.parseDouble(m.group(3))));
          }
        }
      }
      case UNKNOWN -> {}
    }
    return new Summary(collector, pauses);
  }
}
