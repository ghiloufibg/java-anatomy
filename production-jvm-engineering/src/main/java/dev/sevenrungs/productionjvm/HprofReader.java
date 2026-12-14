package dev.sevenrungs.productionjvm;

// A from-scratch reader for the HPROF heap-dump format that HotSpot writes (the file behind
// `jcmd <pid> GC.heap_dump` and HotSpotDiagnosticMXBean.dumpHeap). It answers the first question
// asked of any dump - "which classes have how many live instances, and how many bytes?" - without a
// separate tool, so a leak can be confirmed from a dump file alone.
//
// Format (big-endian). Header: "JAVA PROFILE 1.0.x" NUL, u4 identifier size, u8 timestamp. Then
// records: u1 tag, u4 time, u4 body length, body. Tags used here:
//   0x01 UTF8       : id, then the characters           (names are stored once, by id)
//   0x02 LOAD_CLASS : u4 serial, id class, u4 stack, id name
//   0x0C / 0x1C     : HEAP_DUMP / HEAP_DUMP_SEGMENT, a sequence of sub-records:
//     0x21 INSTANCE_DUMP, 0x22 OBJECT_ARRAY, 0x23 PRIMITIVE_ARRAY, 0x20 CLASS_DUMP, and the GC
// roots
//     0x01-0x08 and 0xFF. Every sub-record must be sized exactly or the rest of the segment is
//     misread, which is why all of them are handled even though only instances are counted.
// Spec: the "HPROF" format description shipped with the JDK sources (heapDumper.cpp's header).
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class HprofReader {

  /** Instances and shallow bytes for one class. */
  public record ClassStats(String className, long instances, long shallowBytes) {}

  /** What a dump contained. */
  public record Summary(String header, int idSize, Map<String, ClassStats> byClass) {
    public long instancesOf(String binaryName) {
      ClassStats s = byClass.get(binaryName);
      return s == null ? 0 : s.instances();
    }
  }

  private HprofReader() {}

  public static Summary read(Path file) throws IOException {
    try (var in =
        new DataInputStream(new BufferedInputStream(Files.newInputStream(file), 1 << 16))) {
      StringBuilder header = new StringBuilder();
      int c;
      while ((c = in.read()) > 0) header.append((char) c);
      int idSize = in.readInt();
      in.readLong(); // timestamp

      Map<Long, String> utf8 = new HashMap<>();
      Map<Long, Long> classNameId = new HashMap<>(); // class object id -> name string id
      Map<Long, long[]> counts = new HashMap<>(); // class object id -> {instances, bytes}
      Map<String, long[]> primitiveArrays = new HashMap<>(); // "byte[]" -> {instances, bytes}

      while (true) {
        int tag;
        try {
          tag = in.readUnsignedByte();
        } catch (EOFException end) {
          break;
        }
        in.readInt(); // microseconds since the header timestamp
        long length = in.readInt() & 0xFFFFFFFFL;
        switch (tag) {
          case 0x01 -> {
            long id = readId(in, idSize);
            byte[] chars = new byte[(int) length - idSize];
            in.readFully(chars);
            utf8.put(id, new String(chars, StandardCharsets.UTF_8));
          }
          case 0x02 -> {
            in.readInt();
            long classId = readId(in, idSize);
            in.readInt();
            classNameId.put(classId, readId(in, idSize));
          }
          case 0x0C, 0x1C -> readSegment(in, length, idSize, counts, primitiveArrays);
          default -> in.skipNBytes(length);
        }
      }

      Map<String, ClassStats> byClass = new HashMap<>();
      counts.forEach(
          (classId, v) -> {
            String name = utf8.getOrDefault(classNameId.get(classId), "<unknown " + classId + ">");
            String binary = name.replace('/', '.');
            byClass.merge(
                binary,
                new ClassStats(binary, v[0], v[1]),
                (a, b) ->
                    new ClassStats(
                        binary,
                        a.instances() + b.instances(),
                        a.shallowBytes() + b.shallowBytes()));
          });
      primitiveArrays.forEach((name, v) -> byClass.put(name, new ClassStats(name, v[0], v[1])));
      return new Summary(header.toString(), idSize, byClass);
    }
  }

  private static long readId(DataInputStream in, int idSize) throws IOException {
    return idSize == 8 ? in.readLong() : in.readInt() & 0xFFFFFFFFL;
  }

  /** Size in bytes of a value of HPROF basic type {@code type}; 2 is an object reference. */
  private static int sizeOf(int type, int idSize) {
    return switch (type) {
      case 2 -> idSize;
      case 4, 8 -> 1; // boolean, byte
      case 5, 9 -> 2; // char, short
      case 6, 10 -> 4; // float, int
      case 7, 11 -> 8; // double, long
      default -> throw new IllegalStateException("unknown HPROF basic type " + type);
    };
  }

  private static void readSegment(
      DataInputStream in,
      long length,
      int idSize,
      Map<Long, long[]> counts,
      Map<String, long[]> primitiveArrays)
      throws IOException {
    long consumed = 0;
    while (consumed < length) {
      int sub = in.readUnsignedByte();
      consumed += 1;
      switch (sub) {
        case 0xFF, 0x05, 0x07 -> consumed += skip(in, idSize); // unknown / sticky class / monitor
        case 0x01 -> consumed += skip(in, 2L * idSize); // JNI global
        case 0x02, 0x03, 0x08 ->
            consumed += skip(in, idSize + 8L); // JNI local, java frame, thread obj
        case 0x04, 0x06 -> consumed += skip(in, idSize + 4L); // native stack, thread block
        case 0x20 -> consumed += readClassDump(in, idSize);
        case 0x21 -> {
          in.skipNBytes(idSize + 4L); // object id, stack serial
          long classId = readId(in, idSize);
          long bytes = in.readInt() & 0xFFFFFFFFL;
          in.skipNBytes(bytes);
          long[] c = counts.computeIfAbsent(classId, k -> new long[2]);
          c[0]++;
          c[1] += bytes + idSize; // field data plus the (modelled) object header slot
          consumed += idSize + 4L + idSize + 4L + bytes;
        }
        case 0x22 -> {
          in.skipNBytes(idSize + 4L);
          long n = in.readInt() & 0xFFFFFFFFL;
          long classId = readId(in, idSize);
          in.skipNBytes(n * idSize);
          long[] c = counts.computeIfAbsent(classId, k -> new long[2]);
          c[0]++;
          c[1] += n * idSize;
          consumed += idSize + 4L + 4L + idSize + n * idSize;
        }
        case 0x23 -> {
          in.skipNBytes(idSize + 4L);
          long n = in.readInt() & 0xFFFFFFFFL;
          int type = in.readUnsignedByte();
          in.skipNBytes(n * sizeOf(type, idSize));
          long[] pc = primitiveArrays.computeIfAbsent(primitiveName(type), k -> new long[2]);
          pc[0]++;
          pc[1] += n * sizeOf(type, idSize);
          consumed += idSize + 4L + 4L + 1L + n * sizeOf(type, idSize);
        }
        default ->
            throw new IOException("unknown HPROF heap sub-record 0x" + Integer.toHexString(sub));
      }
    }
  }

  /** HPROF primitive array element type codes. */
  private static String primitiveName(int type) {
    return switch (type) {
      case 4 -> "boolean[]";
      case 5 -> "char[]";
      case 6 -> "float[]";
      case 7 -> "double[]";
      case 8 -> "byte[]";
      case 9 -> "short[]";
      case 10 -> "int[]";
      case 11 -> "long[]";
      default -> throw new IllegalStateException("unknown HPROF array type " + type);
    };
  }

  private static long skip(DataInputStream in, long n) throws IOException {
    in.skipNBytes(n);
    return n;
  }

  /** Reads a CLASS_DUMP body and returns how many bytes it occupied. */
  private static long readClassDump(DataInputStream in, int idSize) throws IOException {
    long size = 0;
    in.skipNBytes(
        idSize
            + 4L
            + 6L * idSize
            + 4L); // class, stack, super, loader, signers, pd, 2 reserved, instance size
    size += idSize + 4L + 6L * idSize + 4L;

    int constants = in.readUnsignedShort();
    size += 2;
    for (int i = 0; i < constants; i++) {
      in.readUnsignedShort();
      int type = in.readUnsignedByte();
      int v = sizeOf(type, idSize);
      in.skipNBytes(v);
      size += 2 + 1 + v;
    }
    int statics = in.readUnsignedShort();
    size += 2;
    for (int i = 0; i < statics; i++) {
      in.skipNBytes(idSize);
      int type = in.readUnsignedByte();
      int v = sizeOf(type, idSize);
      in.skipNBytes(v);
      size += idSize + 1 + v;
    }
    int fields = in.readUnsignedShort();
    size += 2;
    in.skipNBytes(fields * (idSize + 1L));
    size += fields * (idSize + 1L);
    return size;
  }
}
