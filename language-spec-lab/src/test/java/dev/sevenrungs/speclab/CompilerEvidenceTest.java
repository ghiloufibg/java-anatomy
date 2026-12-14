package dev.sevenrungs.speclab;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.AccessFlag;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Evidence from javac itself (stable diagnostic codes) and from the class files it emits (parsed
 * with the ClassFile API). Nothing is asserted about javac's wording or the exact bytecode, only
 * about what the JLS/JVMS require to be visible.
 */
class CompilerEvidenceTest {

  @Test
  void definiteAssignmentRejectsReadingAnUnassignedLocal() {
    // JLS chapter 16.
    var r =
        InMemoryCompiler.compile(
            "A",
            """
            public class A {
              int f(boolean b) {
                int x;
                if (b) x = 1;
                return x;
              }
            }
            """);
    assertEquals(List.of("compiler.err.var.might.not.have.been.initialized"), r.errorCodes());
  }

  private static final String SHAPES =
      """
      public sealed interface Shape permits Circle, Square {}
      """;

  private static String switchOver(String cases) {
    return "public class Use { static int f(Shape s) { return switch (s) { " + cases + " }; } }";
  }

  @Test
  void sealedSwitchIsExhaustiveWithoutDefaultAndBreaksWhenACaseIsMissing() {
    // JLS 14.11.1.1: a switch over a sealed hierarchy is exhaustive when every permitted subtype is
    // covered - and the compiler re-checks it, so adding a subtype breaks every switch.
    Map<String, String> ok =
        Map.of(
            "Shape",
            SHAPES,
            "Circle",
            "public record Circle(int r) implements Shape {}",
            "Square",
            "public record Square(int w) implements Shape {}",
            "Use",
            switchOver("case Circle c -> 1; case Square q -> 2;"));
    assertTrue(InMemoryCompiler.compile(ok).succeeded(), InMemoryCompiler.compile(ok).toString());

    Map<String, String> missing =
        Map.of(
            "Shape",
            SHAPES,
            "Circle",
            "public record Circle(int r) implements Shape {}",
            "Square",
            "public record Square(int w) implements Shape {}",
            "Use",
            switchOver("case Circle c -> 1;"));
    assertEquals(
        List.of("compiler.err.not.exhaustive"), InMemoryCompiler.compile(missing).errorCodes());
  }

  @Test
  void aRecordIsAFinalClassExtendingRecordWithARecordAttribute() {
    var r = InMemoryCompiler.compile("P", "public record P(int x, String y) {}");
    var f = ClassFileEvidence.inspect(r.classes().get("P"));
    assertEquals("java/lang/Record", f.superClass());
    assertTrue(f.flags().contains(AccessFlag.FINAL));
    assertTrue(f.classAttributes().contains("Record"), f.classAttributes().toString());
    // The canonical members are generated, not written: accessors, equals, hashCode, toString.
    assertTrue(f.methodNames().containsAll(List.of("x", "y", "equals", "hashCode", "toString")));
    assertTrue(
        f.bootstrapMethods().stream().anyMatch(b -> b.startsWith("bootstrap <- ObjectMethods")),
        "equals/hashCode/toString are bound with the ObjectMethods bootstrap: "
            + f.bootstrapMethods());
  }

  @Test
  void anEnumIsAnEnumFlaggedClassWithASyntheticValuesArray() {
    var r = InMemoryCompiler.compile("E", "public enum E { A, B }");
    var f = ClassFileEvidence.inspect(r.classes().get("E"));
    assertEquals("java/lang/Enum", f.superClass());
    assertTrue(f.flags().contains(AccessFlag.ENUM));
    assertTrue(f.fieldNames().contains("$VALUES"), f.fieldNames().toString());
    assertTrue(f.methodNames().containsAll(List.of("values", "valueOf")));
  }

  @Test
  void aSealedInterfaceRecordsItsPermittedSubclasses() {
    var r =
        InMemoryCompiler.compile(
            Map.of(
                "Shape", SHAPES,
                "Circle", "public record Circle(int r) implements Shape {}",
                "Square", "public record Square(int w) implements Shape {}"));
    var f = ClassFileEvidence.inspect(r.classes().get("Shape"));
    assertTrue(f.classAttributes().contains("PermittedSubclasses"), f.classAttributes().toString());
  }

  @Test
  void lambdaStringConcatAndPatternSwitchAreAllInvokedynamic() {
    var r =
        InMemoryCompiler.compile(
            "D",
            """
            import java.util.function.Supplier;
            public class D {
              static Supplier<String> lambda(String who) { return () -> who; }
              static String concat(String a, int b) { return a + b; }
              static int pattern(Object o) {
                return switch (o) { case Integer i -> i; case String s -> s.length(); default -> 0; };
              }
            }
            """);
    var f = ClassFileEvidence.inspect(r.classes().get("D"));
    assertTrue(
        f.bootstrapMethods().contains("metafactory <- LambdaMetafactory"),
        f.bootstrapMethods().toString());
    assertTrue(
        f.bootstrapMethods().contains("makeConcatWithConstants <- StringConcatFactory"),
        f.bootstrapMethods().toString());
    assertTrue(
        f.bootstrapMethods().contains("typeSwitch <- SwitchBootstraps"),
        f.bootstrapMethods().toString());
  }

  @Test
  void nestedClassesShareTheNestAndNeedNoBridgeForPrivateAccess() {
    // JEP 181 (nestmates): private access across a nest is checked by the JVM via NestHost /
    // NestMembers, not by generated access$000 bridge methods.
    var r =
        InMemoryCompiler.compile(
            "O",
            """
            public class O {
              private int secret = 7;
              class I { int peek() { return secret; } }
            }
            """);
    var outer = ClassFileEvidence.inspect(r.classes().get("O"));
    var inner = ClassFileEvidence.inspect(r.classes().get("O$I"));
    assertTrue(outer.classAttributes().contains("NestMembers"), outer.classAttributes().toString());
    assertTrue(inner.classAttributes().contains("NestHost"), inner.classAttributes().toString());
    assertTrue(
        outer.methodNames().stream().noneMatch(n -> n.startsWith("access$")),
        outer.methodNames().toString());
  }

  @Test
  void aBranchingMethodCarriesAStackMapTableForTheVerifier() {
    // JVMS 4.10.1: the type-checking verifier needs a StackMapTable wherever control flow joins.
    var r =
        InMemoryCompiler.compile(
            "V", "public class V { static int f(boolean b) { return b ? 1 : 2; } }");
    var f = ClassFileEvidence.inspect(r.classes().get("V"));
    assertTrue(f.methodAttributes().contains("StackMapTable"), f.methodAttributes().toString());
  }

  @Test
  void aRawListAddThenGetCompilesToACheckcastAtTheUseSite() {
    var r =
        InMemoryCompiler.compile(
            "G",
            """
            import java.util.List;
            public class G { static String first(List<String> l) { return l.get(0); } }
            """);
    var f = ClassFileEvidence.inspect(r.classes().get("G"));
    assertTrue(f.checkcastTargets().contains("java/lang/String"), f.checkcastTargets().toString());
  }
}
