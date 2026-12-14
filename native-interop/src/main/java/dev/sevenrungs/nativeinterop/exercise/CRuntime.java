package dev.sevenrungs.nativeinterop.exercise;

// The exercise: bind a real native library, then try to break it - using the one native library
// guaranteed to exist on every OS the JDK runs on, the C runtime (glibc/musl, macOS libSystem,
// Windows UCRT), reached through Linker.defaultLookup(). No third-party library, no C toolchain,
// no library file name that exists on only one OS.
//
// Deliberately NOT jextract-generated: jextract is a separate LLVM-based release artifact, not a
// Maven dependency. The graded rungs (Strlen, QsortStructs) hand-write their bindings too.
//
// What each bound function teaches:
//  - strtoll: an OUT-POINTER parameter (char** endptr) and errno-based failure (ERANGE)
//  - snprintf: a VARIADIC function (Linker.Option.firstVariadicArg) writing into native memory
//  - memcpy: raw native-to-native copying, used to prove byte round-trips incl. empty input
//
// A CRuntime owns one Arena for its whole lifetime: every MemorySegment it allocates dies when it
// is closed, and any segment handed out stays valid only while it is open.
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.VarHandle;

public final class CRuntime implements AutoCloseable {

  /** The value strtoll parsed and how many bytes of the input it consumed (via {@code endptr}). */
  public record Parsed(long value, int bytesConsumed) {}

  private final Arena arena;
  private final Linker.Option captureErrno = Linker.Option.captureCallState("errno");
  private final StructLayout stateLayout = Linker.Option.captureStateLayout();
  private final VarHandle errnoHandle =
      stateLayout.varHandle(MemoryLayout.PathElement.groupElement("errno"));
  private final MethodHandle strtoll;
  private final MethodHandle snprintf;
  private final MethodHandle memcpy;

  private CRuntime(Arena arena) {
    this.arena = arena;
    Linker linker = Linker.nativeLinker();
    SymbolLookup libc = linker.defaultLookup();
    MemoryLayout sizeT = linker.canonicalLayouts().get("size_t");

    // long long strtoll(const char* s, char** endptr, int base)
    this.strtoll =
        linker.downcallHandle(
            libc.find("strtoll").orElseThrow(),
            FunctionDescriptor.of(JAVA_LONG, ADDRESS, ADDRESS, JAVA_INT),
            captureErrno);
    // int snprintf(char* buf, size_t n, const char* fmt, ...): variadic args start at index 3
    this.snprintf =
        linker.downcallHandle(
            libc.find("snprintf").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT, ADDRESS, sizeT, ADDRESS, JAVA_LONG),
            Linker.Option.firstVariadicArg(3));
    // void* memcpy(void* dst, const void* src, size_t n)
    this.memcpy =
        linker.downcallHandle(
            libc.find("memcpy").orElseThrow(),
            FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, sizeT));
  }

  /** Opens a binding with its own confined arena; close it (try-with-resources) when done. */
  public static CRuntime open() {
    return new CRuntime(Arena.ofConfined());
  }

  /** Allocates {@code size} bytes of native memory scoped to this binding's arena. */
  MemorySegment allocateScratch(long size) {
    return arena.allocate(size);
  }

  /**
   * Parses {@code text} with libc's {@code strtoll}. Out of range input makes libc set {@code errno
   * = ERANGE}; that is captured with {@link Linker.Option#captureCallState} and surfaced as a
   * {@link NativeCallException} instead of the caller needing to know C's error convention.
   */
  public Parsed parseLong(String text, int base) {
    try {
      MemorySegment state = arena.allocate(stateLayout);
      MemorySegment cstr = arena.allocateFrom(text);
      MemorySegment endPtr = arena.allocate(ADDRESS); // the out-parameter: a char* written by C
      long value = (long) strtoll.invokeExact(state, cstr, endPtr, base);
      int errno = (int) errnoHandle.get(state, 0L);
      // C only defines errno on failure (strtoll never clears it on success), so trust it only
      // when the result saturated at LLONG_MAX / LLONG_MIN, the documented ERANGE signal.
      if ((value == Long.MAX_VALUE || value == Long.MIN_VALUE) && errno != 0) {
        throw new NativeCallException("strtoll", errno);
      }
      long consumed = endPtr.get(ADDRESS, 0).address() - cstr.address();
      return new Parsed(value, (int) consumed);
    } catch (Throwable t) {
      throw sneakyRethrow(t);
    }
  }

  /** Formats {@code value} with libc's variadic {@code snprintf("%lld", value)}. */
  public String formatLong(long value) {
    try {
      MemorySegment buf = arena.allocate(32);
      MemorySegment fmt = arena.allocateFrom("%lld");
      int written = (int) snprintf.invokeExact(buf, 32L, fmt, value);
      return buf.getString(0).substring(0, written);
    } catch (Throwable t) {
      throw sneakyRethrow(t);
    }
  }

  /** Copies {@code input} Java -> native, native -> native via memcpy, native -> Java. */
  public byte[] roundTrip(byte[] input) {
    try {
      long n = input.length;
      MemorySegment source = arena.allocate(Math.max(n, 1));
      MemorySegment.copy(input, 0, source, JAVA_BYTE, 0, input.length);
      MemorySegment dest = arena.allocate(Math.max(n, 1));
      MemorySegment ignored = (MemorySegment) memcpy.invokeExact(dest, source, n);
      byte[] out = new byte[input.length];
      MemorySegment.copy(dest, JAVA_BYTE, 0, out, 0, out.length);
      return out;
    } catch (Throwable t) {
      throw sneakyRethrow(t);
    }
  }

  @Override
  public void close() {
    arena.close(); // frees every segment this binding ever allocated, in one step
  }

  private static RuntimeException sneakyRethrow(Throwable t) {
    if (t instanceof RuntimeException re) return re;
    if (t instanceof Error e) throw e;
    return new RuntimeException(t);
  }

  /** A failing native call's {@code errno}, surfaced as a normal Java exception. */
  public static final class NativeCallException extends RuntimeException {
    private final int errno;

    public NativeCallException(String function, int errno) {
      super(function + " failed: errno=" + errno);
      this.errno = errno;
    }

    /** The raw {@code errno} (ERANGE is 34 in glibc, macOS libc and Windows UCRT alike). */
    public int errno() {
      return errno;
    }
  }
}
