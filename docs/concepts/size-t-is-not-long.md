# size_t is not long

**Phase:** 3 · **Runnable:** [`Strlen`](../../native-interop/src/main/java/dev/sevenrungs/nativeinterop/Strlen.java), [`CRuntime`](../../native-interop/src/main/java/dev/sevenrungs/nativeinterop/exercise/CRuntime.java)

1. **Mental model** — C integer types have no fixed width; the platform ABI decides. Declaring a
   native function with the wrong width corrupts arguments or return values instead of failing.
2. **Where it lives** — `Linker.canonicalLayouts()` (JEP 454) maps C names such as `size_t`, `int`,
   `long` to the right `MemoryLayout` for the linker's platform.
3. **Observe it** — `mvn -q -pl native-interop compile exec:exec -Dexec.mainClass=dev.sevenrungs.nativeinterop.Strlen`
   prints `14`. Print `Linker.nativeLinker().canonicalLayouts().get("long").byteSize()` to see this
   machine's width of C `long`.
4. **Break it** — bind a function whose C parameter is `long` with `JAVA_LONG` on a platform where it
   is 4 bytes: the call still "works" and passes garbage in the upper half. Nothing in the JVM can
   detect that; only the descriptor you wrote is trusted.
5. **Version notes** — `canonicalLayouts()` is part of the final FFM API (JDK 22+).
6. **Pitfalls** — "64-bit means `long` is 64 bits" is true on 64-bit Linux/macOS (LP64) and false on
   64-bit Windows (LLP64, `long` is 4 bytes). `size_t` and pointers are 8 bytes on both.
7. **Portability** — the repo uses `canonicalLayouts().get("size_t")` everywhere instead of
   `JAVA_LONG`. The platform *difference* is the lesson; the code does not branch on it.
