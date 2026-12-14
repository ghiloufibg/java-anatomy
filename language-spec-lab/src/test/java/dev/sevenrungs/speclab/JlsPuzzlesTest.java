package dev.sevenrungs.speclab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** JLS rules that are provable by running a few lines, each citing the section it demonstrates. */
class JlsPuzzlesTest {

  static String pick(long x) {
    return "long";
  }

  static String pick(Integer x) {
    return "Integer";
  }

  static String pick(int... x) {
    return "varargs";
  }

  static String pick(Object x) {
    return "Object";
  }

  @Test
  void overloadResolutionPrefersWideningOverBoxingOverVarargs() {
    // JLS 15.12.2: phase 1 allows subtyping and primitive widening only; phase 2 adds boxing;
    // phase 3 adds varargs. int -> long is a phase-1 match, so it wins over Integer and Object.
    assertEquals("long", pick(5));
    assertEquals("Integer", pick(Integer.valueOf(5)));
    assertEquals("Object", pick("text"));
    assertEquals("varargs", pick());
  }

  @Test
  void operandsAreEvaluatedLeftToRight() {
    // JLS 15.7.1: the left operand is fully evaluated (including side effects) before the right.
    int i = 1;
    int result = i++ + ++i; // 1 (i becomes 2), then 3 (i becomes 3)
    assertEquals(4, result);
    assertEquals(3, i);

    int j = 1;
    j = j++; // the old value is stored back: the increment is overwritten
    assertEquals(1, j);

    List<String> order = new ArrayList<>();
    String s = log(order, "a") + log(order, "b") + log(order, "c");
    assertEquals("abc", s);
    assertEquals(List.of("a", "b", "c"), order);
  }

  private static String log(List<String> order, String s) {
    order.add(s);
    return s;
  }

  @Test
  @SuppressWarnings({"unchecked", "rawtypes"})
  void heapPollutionSurfacesAtTheUseSiteNotWhereTheBadValueWasAdded() {
    // JLS 4.6 / 5.1.6: generics are erased; the compiler inserts a cast where a value is *used*.
    List<String> strings = new ArrayList<>();
    ((List) strings).add(42); // heap pollution: no error here, not even at run time
    assertEquals(1, strings.size());
    Object ok = strings.get(0); // still fine: no cast to String is required
    assertEquals(42, ok);
    assertThrows(
        ClassCastException.class,
        () -> {
          String s = strings.get(0); // the inserted checkcast String fails here
        });
  }

  @Test
  void compileTimeConstantsAreFoldedAndIdentical() {
    // JLS 15.29: constant expressions of type String are interned.
    final String a = "foo";
    assertTrue(("f" + "oo") == a);
    String b = "f";
    assertTrue((b + "oo") != a, "not a constant expression: computed at run time");
  }

  @Test
  void integerDivisionTruncatesTowardZeroAndRemainderFollowsTheDividend() {
    // JLS 15.17.2/15.17.3: (a/b)*b + (a%b) == a, so the sign of % follows the dividend.
    assertEquals(-2, -7 / 3);
    assertEquals(-1, -7 % 3);
    assertEquals(1, 7 % -3);
    assertEquals(2, Math.floorMod(-7, 3)); // floorMod follows the divisor instead
  }
}
