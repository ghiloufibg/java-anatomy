# ADR 0004: One helper for starting child JVMs

**Status:** accepted · **Date:** 2026-12-13

## Context
Seven test sites each hand-rolled `new ProcessBuilder(javaBin, ...)`, and most read the child's
output to the end *before* waiting with a timeout. A child that hung would block the test forever;
the timeout never ran.

## Decision
`jvm-testkit` provides `ForkedJvm`: it always uses `${java.home}/bin/java` (the JDK running the
tests, never `PATH`), merges stderr, and drains output on its own thread so the timeout is honoured,
killing the child and attaching its output on expiry.

It is shared **as source, not as a Maven dependency**: each consuming module adds
`../jvm-testkit/src/main/java` to its *test* sources with `build-helper-maven-plugin`.

## Why not a normal dependency
Tried first, and it broke something real. With a (test-scoped) reactor dependency, `exec:exec`
resolves test scope too, so `mvn -pl jvm-internals compile exec:exec ...` failed on a fresh clone
(`jvm-testkit:jar:1.0.0 was not found`), which would have broken every documented single-module
command. The obvious fix, putting `-am` in `.mvn/maven.config`, was worse: `exec:exec` then also
ran on the parent and the helper module, which have no executable. Sharing the one source file avoids
both problems.

## Consequences
- Seven copies became one tested implementation (`ForkedJvmTest` includes a hung child).
- Every `-pl <module>` command in the READMEs works standalone.
- Production code that forks a JVM as part of what it demonstrates (`ContainerProfile`,
  `AttachDiagnostics`) keeps its own few lines rather than depending on test sources.
