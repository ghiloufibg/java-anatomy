# Linux kernel features that shape a JVM

**Status:** reading only. None of these commands were run by this repository (its build runs on
every OS and uses no kernel feature). Treat the commands as starting points to verify on your own
Linux machine, and note which ones this repo could only model — see
[container ergonomics](../concepts/container-ergonomics.md).

## Container limits (cgroups)

- **cgroup v2** (the default on current distributions) exposes `cpu.max` (`"<quota> <period>"` in
  microseconds, or `max <period>`), `memory.max`, `cpu.stat` (`nr_periods`, `nr_throttled`,
  `throttled_usec`) and `memory.current`. cgroup **v1** used `cpu.cfs_quota_us` /
  `cpu.cfs_period_us` / `memory.limit_in_bytes` and reported `throttled_time` in nanoseconds. The
  repo's `CpuStatParser` reads both grammars.
- **CPU quota is time, not cores.** `--cpus=0.5` allows 50 ms of CPU per 100 ms period, spread over
  however many threads run. A JVM that sees 4 processors and runs 4 busy threads exhausts the quota in
  12.5 ms and is then frozen for the rest of the period: latency spikes with no GC and no lock
  involved. The recorded evidence is in `CpuStatParserTest` (33 of 34 periods throttled).
- To see what the JVM decided: `-Xlog:os+container=trace` (JDK 17+), or the `ErgonomicsProbe`.

## Memory

- **Transparent huge pages:** `-XX:+UseTransparentHugePages`. Fewer TLB misses for big heaps, at the
  cost of occasional compaction stalls; check `/sys/kernel/mm/transparent_hugepage/enabled`.
- **`-XX:+AlwaysPreTouch`:** touch the whole heap at startup so page faults are paid up front, not
  during the first requests.
- **NUMA:** `-XX:+UseNUMA` lets the allocator place objects near the allocating thread on
  multi-socket machines. Meaningless on single-socket hardware.
- **Reading RSS vs. NMT:** `ps`/`/proc/<pid>/status` shows what the kernel resident-set sees; JVM
  native memory tracking (see [native memory](../concepts/native-memory-and-metaspace.md)) shows what
  HotSpot allocated. Differences are the allocator and mapped files.

## Profiling

- **Flame graphs with `perf`:** run the JVM with `-XX:+UnlockDiagnosticVMOptions
  -XX:+DebugNonSafepoints -XX:+PreserveFramePointer`, then `perf record -g -p <pid>`; map JIT frames
  with a perf map agent. Prefer JFR first (`ExecutionSample` events) — it needs none of this and is
  what the repo's phases use.
- **`strace -f -c`** on a starting JVM shows the system calls it spends time in (file opens during
  class loading are the usual surprise).

## Why none of this is code here

Each item needs a particular kernel, privilege or CPU, and some need root. Shipping them would make a
green build mean "this machine happens to be Linux and privileged". See
[ADR 0001](../adr/0001-one-portable-tier.md).
