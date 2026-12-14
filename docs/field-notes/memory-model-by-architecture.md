# What litmus tests allow on different CPUs

**Status:** reading only. **Observed by this repo:** x86-64 (Windows 10, 12 logical processors, JDK
25) only. Everything about other architectures below is from the architecture manuals and the
`VarHandle` documentation, **not** from a run here.

The Java Memory Model is the contract; hardware is what *happens* to be stricter than the contract.
A program that is correct only because the CPU is strict is a bug waiting for a different CPU.

| Pattern | JLS/VarHandle guarantee | x86-64 (TSO) | AArch64 (ARMv8) |
|---|---|---|---|
| Store buffering (`StoreBuffering`, plain/opaque) | may show both reads 0 | **can** show it (a store waits in the store buffer while the later load runs) | can show it |
| Store buffering with volatile | forbidden | forbidden | forbidden |
| Message passing, plain flag | may show flag without data | not reordered by hardware, but the JIT may reorder | **can** reorder (stores to different addresses may become visible out of order) |
| Message passing, release/acquire (`AccessModes`) | forbidden | forbidden | forbidden |
| Independent reads of independent writes (IRIW), plain | may disagree | cannot (multi-copy atomic) | allowed by the architecture only in older non-multi-copy-atomic designs; ARMv8 is multi-copy atomic |

How the JIT keeps the contract on each CPU (this is why a volatile store is "expensive" on x86 but a
release store is not): on x86-64 a release store and an acquire load are ordinary `mov`s, and only a
volatile store needs an extra full fence for the store→load case; on AArch64 they compile to
`stlr`/`ldar` (release/acquire instructions).

**What this means for the tests in this repo.** `AccessModes` asserts release/acquire = 0 violations
(guaranteed everywhere) and only *prints* the opaque count. On this x86 machine that count was 0 in
100,000 trials. That is the hardware being strict, not evidence of safety; run the same class on an
ARM machine (for example Apple silicon or a Graviton instance) and you may see it non-zero. If you
do, that is the lesson working, not a bug.

Sources: Intel SDM vol. 3 §8.2 (x86 memory ordering), Arm ARM (ARMv8 memory model),
`java.lang.invoke.VarHandle` class documentation, JLS §17.4.
