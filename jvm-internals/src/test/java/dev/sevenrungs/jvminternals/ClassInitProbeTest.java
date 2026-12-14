package dev.sevenrungs.jvminternals;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class ClassInitProbeTest {

  /**
   * One test method on purpose: a class initializes once per JVM, so the observable order exists
   * only for the first touch. No other test in this module touches Base, Derived or Untouched.
   */
  @Test
  void initializationHappensOnFirstNonConstantUseAndSuperclassFirst() {
    ClassInitProbe.LOG.clear();

    int constant = ClassInitProbe.Derived.CONSTANT; // inlined by javac: no initialization
    String name = ClassInitProbe.Untouched.NAME; // same
    assertEquals(5, constant);
    assertEquals("untouched", name);
    assertEquals(
        List.of(), ClassInitProbe.LOG, "reading compile-time constants initializes nothing");

    int value = ClassInitProbe.Derived.nonConstant; // first real use: initialize Derived
    assertEquals(7, value);
    assertEquals(
        List.of("Base.<clinit>", "Derived.<clinit>", "Derived.compute"),
        ClassInitProbe.LOG,
        "superclass initializer first, then the subclass's static initializers in textual order");
    assertFalse(ClassInitProbe.LOG.contains("Untouched.<clinit>"));
  }

  @Test
  @Timeout(30)
  void mutuallyDependentInitializersDeadlockBothThreads() throws InterruptedException {
    var result = ClassInitProbe.deadlock(1500);
    assertTrue(result.xThreadAlive(), "thread initializing X must still be blocked");
    assertTrue(result.yThreadAlive(), "thread initializing Y must still be blocked");
  }
}
