# Glossary

Only terms this repo actually uses. Each points to where it matters.

- **ABA problem** — a CAS succeeds because a value is back to what it was, though the structure changed in between (`AbaDemo`).
- **Arena** — owner of the lifetime of off-heap memory segments; closing it frees them all and makes
  every segment unusable (Phase 3, `CRuntime`).
- **CFS quota / throttling** — Linux scheduler cap on CPU time per period; a group that exhausts it
  is paused until the next period (`CpuStatParser`).
- **cgroup** — Linux kernel mechanism limiting a process group's CPU/memory; what containers use.
  Linux-only; this repo emulates its *effect on JVM ergonomics*, not the kernel (Phase 6).
- **Class initialization** — running a class's `<clinit>` once, on first use, under a per-class lock (`ClassInitProbe`).
- **Cleaner** — runs an action after an object becomes unreachable; the supported replacement for `finalize()` (`ReferenceKinds`).
- **Coder (String)** — 0 = Latin-1 (1 byte per char), 1 = UTF-16 (2 bytes per char) in `String`'s backing array (`LibraryInternals`).
- **Compressed oops** — 32-bit object references used when the heap is small enough; affects object
  layout (`LayoutProbe`).
- **Downcall / upcall** — Java calling native code / native code calling a Java method through a
  function pointer (`Strlen`, `QsortStructs`).
- **Ergonomics** — HotSpot's automatic choice of collector, heap size and thread counts from the
  machine it believes it runs on (Phase 6).
- **errno** — C's per-thread error code, set by failing library calls; captured with
  `Linker.Option.captureCallState` (`CRuntime`).
- **Escape analysis** — JIT analysis proving an object does not escape a method, allowing scalar
  replacement so it is never allocated (`EscapeProbe`).
- **Heap pollution** — a generic variable referring to an object of the wrong type, discovered only at a later cast (`JlsPuzzlesTest`).
- **Helping** — in lock-free algorithms, one thread finishing another thread's half-done step so nobody waits (`MichaelScottQueue`).
- **CDS (Class-Data Sharing)** — a memory-mappable archive of parsed, verified classes that speeds startup; only jar classes are archived in a dynamic archive (`CdsProbe`).
- **False sharing** — threads slowed by writing different variables in the same cache line (`FalseSharing`).
- **Hidden class** — a class not discoverable by name, used for generated code (`IndyForge`).
- **Humongous object** — in G1, an object over half a region's size, allocated in its own regions.
- **JFR** — Java Flight Recorder, the low-overhead event recorder built into the JVM.
- **Litmus test** — a tiny concurrent program whose possible outcomes expose a memory model's rules
  (`StoreBuffering`, jcstress tests).
- **LLP64 / LP64** — C data models. 64-bit Windows is LLP64 (`long` = 4 bytes); 64-bit Linux and
  macOS are LP64 (`long` = 8). `size_t` and pointers are 8 bytes in both.
- **Mark word** — the first word of an object header: identity hash, lock and GC state.
- **Metaspace** — native memory holding class metadata; replaced PermGen in JDK 8 (`NativeMemoryProbe`).
- **Nest (nestmates)** — classes compiled together that may access each other's private members without bridge methods, JEP 181.
- **NMT** — Native Memory Tracking: HotSpot's accounting of its own native allocations, `-XX:NativeMemoryTracking` (`NativeMemoryProbe`).
- **OSR** — on-stack replacement: compiling a loop that is already running (`JitWatch`).
- **Out-pointer** — a pointer parameter the callee writes a result through, e.g. `char** endptr`
  (`CRuntime.parseLong`).
- **Pinning** — a virtual thread stuck to its carrier thread while blocked; what JEP 491 reduced for
  `synchronized` (`PinDemo`).
- **Safepoint** — a point at which the JVM can stop all Java threads for operations like GC.
- **Scalar replacement** — replacing an object by its fields in registers (see escape analysis).
- **Server-class machine** — HotSpot's test (≥2 CPUs and about 1792 MB) for choosing G1 over Serial
  (`GcSelectionModel`).
- **size_t** — C's unsigned type for sizes; width follows the platform ABI.
- **Species (Vector API)** — a combination of element type and vector shape; the preferred one is chosen from the CPU (`SpeciesProbe`).
- **StackMapTable** — class-file attribute giving the verifier the types at each branch target, JVMS 4.10.1.
- **Tiered compilation** — interpreter → C1 (levels 1–3) → optimizing compiler (level 4) (`JitWatch`).
- **TLAB** — thread-local allocation buffer: a thread's private slice of eden, making `new` a pointer bump (`TlabWatch`).
- **Variadic function** — C function taking `...` arguments, such as `snprintf`; needs
  `Linker.Option.firstVariadicArg`.
