# jvm-testkit — starting child JVMs portably

`ForkedJvm` starts a child JVM from the JDK that is running the tests (`java.home`), never from
`PATH`, merges stderr, and drains output on its own thread so a hung child hits the timeout instead of
blocking the test forever (the old pattern read the output to the end *before* waiting, so its
timeout never ran). On timeout the child is killed and the exception carries its output so far.

It is a test-scoped dependency of the modules that fork JVMs. See
[ADR 0004](../docs/adr/0004-shared-child-jvm-helper.md).
