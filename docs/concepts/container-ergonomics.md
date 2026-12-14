# Container ergonomics

**Phase:** 6 · **Runnable:** [`ContainerProfile`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/ContainerProfile.java), [`GcSelectionModel`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/GcSelectionModel.java), [`ErgonomicsProbe`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/ErgonomicsProbe.java)

1. **Mental model** — the JVM picks its collector, heap size and thread counts from *how many CPUs
   and how much memory it believes it has*. In a container that belief comes from cgroup limits.
2. **Where it lives** — `src/hotspot/os/linux/cgroupSubsystem_linux.cpp` (reading limits);
   `os::is_server_class_machine()` (G1 needs ≥2 CPUs **and** about 1792 MB, else Serial);
   default max heap is 25% of memory.
3. **Observe it** — `ContainerProfileTest` forks child JVMs with
   `-XX:ActiveProcessorCount=N -XX:MaxRAM=M` and reads `Runtime`/`ManagementFactory` back via
   `ErgonomicsProbe`. 1 CPU/512 MB → Serial; 2 CPU/2 GB → G1; 1 CPU/4 GB → still Serial.
4. **Break it** — the trap: 4 CPUs with only 512 MB. A real container picks Serial; the flags on
   the machine this was written on picked **G1**, because `MaxRAM` does not override the memory
   half of the server-class test. That gap is why `GcSelectionModel` exists as a tested model.
5. **Version notes** — cgroup v1 support since JDK 10, cgroup v2 since JDK 15 (per the Phase 6
   README's citations).
6. **Pitfalls** — a fractional CPU quota rounds *up* for the processor count (1.5 → 2), yet the
   kernel still throttles at 1.5 CPUs' worth of time; GC and JIT threads sized for 2 then fight for
   quota. See [`CpuStatParser`](../../production-jvm-engineering/src/main/java/dev/sevenrungs/productionjvm/CpuStatParser.java) for the recorded evidence (33 of 34 periods throttled).
7. **Portability** — the flags work on every OS. CFS throttling is Linux-kernel behaviour and is
   *not* reproduced; it is kept as a recorded run plus a parser.
