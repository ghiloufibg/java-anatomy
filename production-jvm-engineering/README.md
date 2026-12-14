# Phase 6 — Production JVM engineering: JFR, GC tuning, containers

Running a JVM in production is defined by one habit: evidence before flags. JFR (JEP 328) is a
low-overhead, always-on recorder built into the runtime, and its streaming form (JEP 349) turns
it into a live signal source. Every subsystem the earlier phases studied emits events here: GC
phases, allocation samples, monitor contention, virtual-thread pinning. Reading a container's
cgroup limits the same way the JVM itself does is the other half — predicting the GC and heap it
will pick before the pager goes off.

## Medium — `OrderService`: your own JFR event

A custom event with labels, categories, units, and `@StackTrace(false)` — stack capture is the
expensive part of JFR overhead, so it's opt-in, not default. Runs verbatim as in the artifact.

```
java -XX:StartFlightRecording=filename=orders.jfr OrderService
jfr summary orders.jfr
jfr print --events com.acme.OrderProcessed orders.jfr
```

Real captured output:

```
 com.acme.OrderProcessed                   500         12690

com.acme.OrderProcessed {
  startTime = 19:55:49.216 (2026-09-14)
  duration = 1.21 ms
  orderId = "o-0"
  lines = 1
  totalCents = 2.0 kB
  cached = false
  eventThread = "main" (javaThreadId = 3)
}
```

`OrderServiceTest` proves the same thing as a real assertion: a `Recording` is started, two orders
are processed, the recording is dumped, and `RecordingFile.readAllEvents` reads the two events
back with their exact field values — not just that the `Event` subclass compiles.

## Hard — `LiveGcWatch`: JFR event streaming as a live signal source

An in-process `RecordingStream` keeping a pause histogram, an allocation rate, and a contention
log, printing a p99 estimate on every flush. The same API works remotely over JMX
(`RemoteRecordingStream`).

### `EventSettings.withThrottle(String)` does not exist on this JDK

The artifact's own snippet calls `rs.enable("jdk.ObjectAllocationSample").withThrottle("150/s")`.
Reflecting over the real `jdk.jfr.EventSettings` class on this JDK shows no such method — the
only methods are `with(String,String)`, `withStackTrace()`, `withoutStackTrace()`,
`withoutThreshold()`, `withPeriod(Duration)` and `withThreshold(Duration)`. The real way to set
`jdk.ObjectAllocationSample`'s "throttle" setting is the generic key/value form:

```java
rs.enable("jdk.ObjectAllocationSample").with("throttle", "150/s");
```

— the same key a `.jfc` settings file would use for that event. Fixed and verified end to end:
pause histogram, allocation-rate sampling, and (separately, with a real contended lock)
monitor-contention events all work correctly with this correction.

Run it for real (real captured output, `-Xmx64m` to force visible GC activity quickly):

```
GC pauses: 29, p99 < 4096 us, alloc ~984.1 MB/s
GC pauses: 61, p99 < 8192 us, alloc ~1225.8 MB/s
GC pauses: 92, p99 < 8192 us, alloc ~1274.0 MB/s
```

`LiveGcWatchTest` drives `LiveGcWatch.wire` against a real `RecordingStream` while a real
allocation loop runs, and blocks (via a `CountDownLatch`) until at least one real
`jdk.ObjectAllocationSample` event is delivered — proving the corrected API usage actually works,
not just that it compiles.

Guru question the artifact leaves open: why must the streaming callbacks never block, and what
happens to the JFR disk repository if they do? (Hint: `jdk.jfr.internal` and the repository's
chunk rotation — a slow callback backs up the queue the recorder thread is trying to drain.)

## Guru — `ContainerProfile`: predicting the JVM's ergonomics from container limits, on any OS

The guru rung and the exercise call for `docker run --cpus=... --memory=... eclipse-temurin:25
...`. Docker is not available on every machine, and the cgroup files it manipulates exist only on
Linux, so this repository reproduces the *decisions* a container would cause without the container.

HotSpot's container detection (`src/hotspot/os/linux/cgroupSubsystem_linux.cpp`) reads the
cgroup limits and feeds them to the same ergonomics code that two ordinary flags feed:
`-XX:ActiveProcessorCount=N` (how many CPUs the JVM believes it has) and `-XX:MaxRAM=M` (how much
memory it believes it has, which drives the default max heap). `ContainerProfile(cpus, memoryBytes)`
starts a child JVM with exactly those two flags, so it makes the same CPU-count and heap-size
decisions a container with those limits would — on Windows, macOS or Linux, with no root, no shell
and no cgroups.

`ErgonomicsProbe` reports what such a JVM sees about itself via `Runtime`/`ManagementFactory` —
more convincing, and more idiomatically Java, than grepping `-XX:+PrintFlagsFinal`'s text dump.

### What `ContainerProfileTest` checks against real child JVMs

| Profile | Processors | Collector (bean names) | Max heap |
|---|---|---|---|
| 1 CPU / 512 MB | 1 | Serial (`Copy,MarkSweepCompact`) | a quarter of 512 MB, within a tolerance |
| 2 CPU / 2 GB | 2 | G1 (`G1 Young Generation`, `G1 Old Generation`) | — |
| 1 CPU / 4 GB | 1 | Serial — generous memory does not make one CPU "server class" | — |

`Runtime.maxMemory()` (the usable heap) reports a few percent under the `-XX:MaxHeapSize` flag's
own value (129,761,280 vs. 134,217,728 for 512 MB at the default 25%) — generational layout and
alignment overhead the flag value doesn't show — so the test asserts on it with a tolerance.

### What the flags cannot reproduce: `GcSelectionModel`

G1 needs a "server-class machine": at least 2 processors **and** roughly 1792 MB of memory
(`os::is_server_class_machine()`). The memory half of that test reads the machine's physical
memory, which `-XX:MaxRAM` does not override. Checked on the machine this was ported on (Windows x64,
JDK 25): `-XX:ActiveProcessorCount=4 -XX:MaxRAM=512m` still selects **G1**, where a real 512 MB
container selects **Serial**. So the rule is written down as `GcSelectionModel`, a pure function
tested by table — a *model of the documented rule*, not an observation of a container — and the
child-JVM tests above only use inputs the flags can faithfully reproduce.

The earlier version of this section noted the same nuance from a real cgroup: **1.5 CPU alone is
not enough to pick G1.** Rounded up to 2 processors but with only 512 MB, Serial is *still*
chosen — both thresholds must be crossed. The artifact's own paired example
(`--cpus=1.5 --memory=2g`) crosses both, which is why it reads as "1.5 CPU picks G1" when it's
really "1.5 CPU *and* 2 GB together do."

### The CPU-quota-throttling trap: recorded, not run

CFS bandwidth throttling is behaviour of the Linux kernel; no flag reproduces it and nothing in
Java can fake it honestly. So it is kept as *recorded evidence plus a parser*, not a live demo.
`CpuStatParser` reads `cpu.stat` text in both cgroup grammars (v1 `throttled_time` in nanoseconds,
v2 `throttled_usec` in microseconds), and `CpuStatParserTest` runs it over a run recorded earlier
on a Linux host with cgroup v1: four threads spinning for 3 seconds under a 0.2-CPU quota produced

```
cpu.stat: nr_periods=34 nr_throttled=33 throttled_time=11.038s
```

— 33 of 34 accounting periods ran out of quota (`throttledFraction()` is about 0.97). That is the
"CPU is slow but it isn't the GC" trap the artifact warns about. To observe it live, run any JVM
under a real Linux cgroup quota (for example `docker run --cpus=0.2`) and read its `cpu.stat`;
the parser here will read what you get.

## Exercise: a flight deck for one service

`OrderHttpService` is a minimal HTTP endpoint (`com.sun.net.httpserver.HttpServer`, virtual
thread per request) with a realistic allocation profile (string concatenation, not
`StringBuilder`, on purpose) and a deliberately contended `synchronized` pricing cache.
`FlightDeck` is the JFR streaming sidecar: p99 GC pause, allocation rate, monitor contention time,
and `jdk.VirtualThreadPinned` count, exported as one `Metrics` snapshot per run.

Run it under load, per collector:

```
java -XX:+UseG1GC         -cp target/classes dev.sevenrungs.productionjvm.OrderHttpService 5 0
java -XX:+UseZGC          -cp target/classes dev.sevenrungs.productionjvm.OrderHttpService 5 0
java -XX:+UseShenandoahGC -cp target/classes dev.sevenrungs.productionjvm.OrderHttpService 5 0
```

Real captured numbers, five seconds each, under concurrent load (25 requests/round via `curl`):

```
G1:         FLIGHTDECK gcPauseCount=1 p99GcPauseUpperBoundMicros=8192 allocRateBytesPerSecond=3072209.5 monitorContentionMillis=0 virtualThreadPinnedEvents=0
ZGC:        FLIGHTDECK gcPauseCount=5 p99GcPauseUpperBoundMicros=32   allocRateBytesPerSecond=2811650.4 monitorContentionMillis=0 virtualThreadPinnedEvents=0
Shenandoah: FLIGHTDECK gcPauseCount=0 p99GcPauseUpperBoundMicros=2    allocRateBytesPerSecond=5965341.2 monitorContentionMillis=4 virtualThreadPinnedEvents=0
```

**A real finding, not an assumption**: `virtualThreadPinnedEvents=0` under all three collectors,
every time. The service's request handler runs the pricing lookup inside a plain `synchronized`
block on a virtual thread — exactly the pattern that used to pin the carrier thread. JEP 491
(*Synchronize Virtual Threads without Pinning*, JDK 24) removed that pinning for `synchronized`
specifically, and this is that fix confirmed live, not read about: the event genuinely never
fires for this workload on JDK 25. (A `jdk.VirtualThreadPinned` event still exists for the causes
JEP 491 didn't remove — blocking inside a native frame, for instance — `FlightDeck` is watching
for it regardless.)

`FlightDeckSmokeTest` is the fast, always-run check: it runs this exact service confined to a
1-CPU/512 MB `ContainerProfile` under G1 (the one collector guaranteed to behave identically everywhere),
fires 20 real HTTP requests at it, and asserts the flight deck's exported metrics are all present
and non-negative. The full three-collector run under sustained load above is a manual step, same
as every other phase's heavier benchmark.

### The one-page runbook

| Symptom | Open this event | Look at this field | Change this flag |
|---|---|---|---|
| Response latency spikes correlate with GC | `jdk.GCPhasePause` | `duration`, and the p99 bucket `FlightDeck`/`LiveGcWatch` report | Switch to generational ZGC (`-XX:+UseZGC`) for pause-sensitive services; raise the heap if pauses are frequent |
| Steady-state throughput is low but GC looks fine | `jdk.ObjectAllocationSample` | `weight` summed over time (allocation rate) | Find and cut the allocation hot path (`objectClass`, `stackTrace` on the event); a rate this high before optimizing is a real number to act on, not a guess |
| A handler occasionally stalls under concurrency | `jdk.JavaMonitorEnter` | `duration`, `monitorClass`, the blocked thread's `stackTrace` | Narrow the critical section, or switch the lock to a `java.util.concurrent` structure sized for the real contention, not assumed contention |
| Virtual-thread throughput doesn't scale with load | `jdk.VirtualThreadPinned` | the pinning `stackTrace` | If it's `synchronized`, confirm the JDK is 24+ (JEP 491) before assuming a real bug; if it's native I/O or a legacy `synchronized` under an old JDK, move it off the virtual thread's carrier path |
| CPU-bound work is "slow" but GC and locks both look clean | `os::container` / `cpu.stat` (no JFR event; on Linux read the cgroup's `cpu.stat` directly and parse it as `CpuStatParser` does) | `nr_throttled`, `throttled_time` | Raise the CPU quota, or set `-XX:ActiveProcessorCount` to decouple GC/JIT thread counts from a fractional quota that's throttling them |
| The service silently underuses a bigger box | (no event; read ergonomics directly, as `ErgonomicsProbe` does) | `Runtime.availableProcessors()`, `Runtime.maxMemory()` vs. the box's real specs | Check the cgroup limits (`docker run --cpus`/`--memory`, or the Kubernetes resource spec) actually match intent — a rounding-up CPU quota or an unset memory limit silently picks the wrong GC or heap size |

## Running the tests

```
mvn -q -pl production-jvm-engineering -am install
```

Every test in this module runs on every OS and is never skipped: `ContainerProfileTest` and
`FlightDeckSmokeTest` confine child JVMs with `-XX:ActiveProcessorCount`/`-XX:MaxRAM`, not with
kernel cgroups.

## Diagnosing a running JVM with only the JDK

`DiagnosticsTest` exercises, through JDK APIs only: monitor-deadlock detection with `ThreadMXBean`
(`DeadlockDiagnostics`); a leak shown by two class histograms and a heap dump (`LeakDiagnostics`);
safepoints from JFR events (`SafepointWatch`); and inspecting *another* JVM by pid through the Attach
API plus JMX (`AttachDiagnostics`). The same code runs on every OS. See
[the concept card](../docs/concepts/production-diagnostics.md) for what each proves and its limits.
