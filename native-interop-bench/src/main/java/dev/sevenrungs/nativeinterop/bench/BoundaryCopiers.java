package dev.sevenrungs.nativeinterop.bench;

// Three ways to copy a Java byte[] with the C runtime's memcpy (present on every OS the JDK runs
// on, via Linker.defaultLookup()), differing only in how the bytes reach native code:
//  - viaOffHeapCopy: copy into freshly allocated off-heap segments, memcpy, copy back out
//  - viaCriticalHeap: Linker.Option.critical(true) lets a downcall take HEAP segments directly,
//    so memcpy runs on the arrays in place - no copy in, no copy out (JEP 454)
//  - viaArrayCopy: System.arraycopy, the pure-Java baseline (the JIT intrinsic for the same job)
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

public final class BoundaryCopiers {

  private final MethodHandle memcpyOffHeap;
  private final MethodHandle memcpyCritical;

  public BoundaryCopiers() {
    Linker linker = Linker.nativeLinker();
    var memcpyAddress = linker.defaultLookup().find("memcpy").orElseThrow();
    MemoryLayout sizeT = linker.canonicalLayouts().get("size_t");
    // void* memcpy(void* dst, const void* src, size_t n)
    this.memcpyOffHeap =
        linker.downcallHandle(
            memcpyAddress, FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS, sizeT));
    // Same function, declared void: the returned pointer (== dst) is never used, and critical
    // downcalls are about not paying for anything the call does not need.
    this.memcpyCritical =
        linker.downcallHandle(
            memcpyAddress,
            FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, sizeT),
            Linker.Option.critical(true));
  }

  public byte[] viaOffHeapCopy(byte[] src) {
    try (Arena arena = Arena.ofConfined()) {
      long n = src.length;
      MemorySegment in = arena.allocate(Math.max(n, 1));
      MemorySegment out = arena.allocate(Math.max(n, 1));
      MemorySegment.copy(src, 0, in, JAVA_BYTE, 0, src.length);
      MemorySegment ignored = (MemorySegment) memcpyOffHeap.invokeExact(out, in, n);
      byte[] result = new byte[src.length];
      MemorySegment.copy(out, JAVA_BYTE, 0, result, 0, result.length);
      return result;
    } catch (Throwable t) {
      throw rethrow(t);
    }
  }

  public byte[] viaCriticalHeap(byte[] src) {
    try {
      byte[] result = new byte[src.length];
      memcpyCritical.invokeExact(
          MemorySegment.ofArray(result), MemorySegment.ofArray(src), (long) src.length);
      return result;
    } catch (Throwable t) {
      throw rethrow(t);
    }
  }

  public byte[] viaArrayCopy(byte[] src) {
    byte[] result = new byte[src.length];
    System.arraycopy(src, 0, result, 0, src.length);
    return result;
  }

  private static RuntimeException rethrow(Throwable t) {
    if (t instanceof RuntimeException re) return re;
    if (t instanceof Error e) throw e;
    return new RuntimeException(t);
  }
}
