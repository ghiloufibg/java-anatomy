package dev.sevenrungs.concurrency;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

class LockFreeTest {

  @Test
  void naiveStackIsCorruptedByAba() {
    var o = AbaDemo.naive();
    assertTrue(o.staleCasSucceeded(), "the stale CAS wrongly succeeds: top is A again");
    // The correct stack is [A, C]. The stale CAS installed B as top: B was already popped (it is
    // resurrected) and A, a live element, is unreachable (lost). C survives only because B's old
    // next pointer happens to still point at it.
    assertEquals(List.of("B", "C"), o.stackAfter());
    assertFalse(o.stackAfter().contains("A"), "A, a live element, was lost: " + o.stackAfter());
  }

  @Test
  void stampedStackRejectsTheStaleCas() {
    var o = AbaDemo.stamped();
    assertFalse(o.staleCasSucceeded(), "the stamp changed, so the stale CAS must fail");
    assertEquals(List.of("A", "C"), o.stackAfter());
  }

  @Test
  void queueIsFifoSingleThreaded() {
    var q = new MichaelScottQueue<Integer>();
    assertNull(q.dequeue());
    for (int i = 0; i < 100; i++) q.enqueue(i);
    for (int i = 0; i < 100; i++) assertEquals(i, q.dequeue());
    assertNull(q.dequeue());
  }

  @Test
  @Timeout(60)
  void queueLosesAndDuplicatesNothingUnderContention() throws InterruptedException {
    var q = new MichaelScottQueue<Integer>();
    int producers = 4, consumers = 4, perProducer = 50_000, total = producers * perProducer;
    Set<Integer> seen = ConcurrentHashMap.newKeySet();
    AtomicInteger duplicates = new AtomicInteger();
    AtomicInteger taken = new AtomicInteger();

    List<Thread> threads = new ArrayList<>();
    for (int p = 0; p < producers; p++) {
      int base = p * perProducer;
      threads.add(
          Thread.ofPlatform()
              .start(
                  () -> {
                    for (int i = 0; i < perProducer; i++) q.enqueue(base + i);
                  }));
    }
    for (int c = 0; c < consumers; c++) {
      threads.add(
          Thread.ofPlatform()
              .start(
                  () -> {
                    while (taken.get() < total) {
                      Integer v = q.dequeue();
                      if (v == null) {
                        Thread.onSpinWait();
                        continue;
                      }
                      taken.incrementAndGet();
                      if (!seen.add(v)) duplicates.incrementAndGet();
                    }
                  }));
    }
    for (Thread t : threads) t.join();

    assertEquals(0, duplicates.get(), "an element was dequeued twice");
    assertEquals(total, seen.size(), "an element was lost");
  }

  @Test
  @Timeout(60)
  void perProducerOrderIsPreserved() throws InterruptedException {
    // FIFO per producer: values from one producer must come out in the order it enqueued them.
    var q = new MichaelScottQueue<int[]>();
    int producers = 3, per = 20_000;
    List<Thread> ts = new ArrayList<>();
    for (int p = 0; p < producers; p++) {
      int id = p;
      ts.add(
          Thread.ofPlatform()
              .start(
                  () -> {
                    for (int i = 0; i < per; i++) q.enqueue(new int[] {id, i});
                  }));
    }
    for (Thread t : ts) t.join();
    int[] last = new int[producers];
    java.util.Arrays.fill(last, -1);
    int[] v;
    int count = 0;
    while ((v = q.dequeue()) != null) {
      assertTrue(v[1] > last[v[0]], "out of order for producer " + v[0]);
      last[v[0]] = v[1];
      count++;
    }
    assertEquals(producers * per, count);
  }
}
