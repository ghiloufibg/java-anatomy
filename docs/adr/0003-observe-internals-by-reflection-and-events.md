# ADR 0003: Observe internals through reflection and JFR, assert only invariants

**Status:** accepted · **Date:** 2026-12-13

## Context
Teaching JVM internals means showing private state (a `HashMap` bin's class, an `ArrayList`
capacity) and runtime decisions (JIT tiers, safepoints). Text scraping (`-XX:+PrintCompilation`,
`jcmd` output) is fragile and ties examples to a shell; hard-coded numbers tie them to a machine.

## Decision
1. Read private JDK state with reflection under explicit `--add-opens` flags wired into the module's
   exec and Surefire configuration. If a field disappears, the test fails with a clear message.
2. Observe runtime behaviour through typed JFR events and standard MBeans, not text output.
3. Assert only what a specification or the JDK's own source *states* (invariants: "never a tree bin
   below capacity 64", "growth is old + old/2", "release/acquire forbids stale reads"). Print
   everything timing-, hardware- or build-dependent (tiers visited, SIMD width, opaque-mode
   violations); never assert it.
4. Wait on the observable event with a bounded poll, never a fixed sleep.

## Consequences
- Examples are coupled to the JDK version in a visible way (private field names) — the enforcer
  already requires JDK 25+, and a rename produces a precise failure, not a wrong green.
- Slower machines take longer instead of failing spuriously.
- Findings that surprised the author (the two maps treeify at different insertions; the
  class-init deadlock invisible to `ThreadMXBean`; a wrong first prediction about ABA) are recorded
  in the concept cards, because they are the learning.
