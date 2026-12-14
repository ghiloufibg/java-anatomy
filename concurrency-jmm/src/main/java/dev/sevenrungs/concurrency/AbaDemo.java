package dev.sevenrungs.concurrency;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicStampedReference;

/**
 * The ABA problem, reproduced deterministically (no timing, no luck) by interleaving two logical
 * threads by hand.
 *
 * <p>A Treiber stack pops with {@code compareAndSet(top, A, A.next)}. CAS only asks "is top still
 * {@code A}?" - not "has anything happened to the stack since I looked?". If another thread pops
 * {@code A}, pops {@code B}, then pushes the <em>same node object</em> {@code A} back, the CAS
 * still succeeds, but the {@code A.next} it read earlier ({@code B}) is stale: the already-popped
 * {@code B} is resurrected as the top and the live element {@code A} is lost.
 *
 * <p>On a garbage-collected heap this needs node <em>reuse</em> (here a hand-made free list), which
 * is exactly why pooling nodes in Java brings back a bug the GC otherwise rules out.
 *
 * <p>The fix shown is a version stamp ({@link AtomicStampedReference}): the same CAS now compares
 * (reference, stamp), and the recycled {@code A} carries a new stamp.
 */
public final class AbaDemo {

  /** A stack node; {@code next} is mutable so a node can be recycled. */
  static final class Node {
    final String value;
    Node next;

    Node(String value) {
      this.value = value;
    }
  }

  /** Unsafe: CAS on the reference alone. Split pop so a test can interleave another thread. */
  static final class NaiveStack {
    final AtomicReference<Node> top = new AtomicReference<>();

    void push(Node n) {
      Node t;
      do {
        t = top.get();
        n.next = t;
      } while (!top.compareAndSet(t, n));
    }

    /** First half of pop: what a thread saw before being descheduled. */
    Node[] beginPop() {
      Node t = top.get();
      return new Node[] {t, t == null ? null : t.next};
    }

    /** Second half of pop: the CAS that wrongly succeeds after an ABA. */
    boolean finishPop(Node[] seen) {
      return top.compareAndSet(seen[0], seen[1]);
    }

    Node pop() {
      Node[] seen = beginPop();
      while (seen[0] != null && !finishPop(seen)) seen = beginPop();
      return seen[0];
    }

    List<String> contents() {
      List<String> out = new ArrayList<>();
      for (Node n = top.get(); n != null; n = n.next) out.add(n.value);
      return out;
    }
  }

  /** Safe: the same algorithm, CAS on (reference, stamp). */
  static final class StampedStack {
    final AtomicStampedReference<Node> top = new AtomicStampedReference<>(null, 0);

    void push(Node n) {
      int[] stamp = new int[1];
      Node t;
      do {
        t = top.get(stamp);
        n.next = t;
      } while (!top.compareAndSet(t, n, stamp[0], stamp[0] + 1));
    }

    /** What a thread saw: node, its next, and the stamp. */
    Object[] beginPop() {
      int[] stamp = new int[1];
      Node t = top.get(stamp);
      return new Object[] {t, t == null ? null : t.next, stamp[0]};
    }

    boolean finishPop(Object[] seen) {
      int stamp = (Integer) seen[2];
      return top.compareAndSet((Node) seen[0], (Node) seen[1], stamp, stamp + 1);
    }

    Node pop() {
      Object[] seen = beginPop();
      while (seen[0] != null && !finishPop(seen)) seen = beginPop();
      return (Node) seen[0];
    }

    List<String> contents() {
      List<String> out = new ArrayList<>();
      for (Node n = top.getReference(); n != null; n = n.next) out.add(n.value);
      return out;
    }
  }

  /** Result of the scripted interleaving. */
  public record Outcome(boolean staleCasSucceeded, List<String> stackAfter) {}

  /**
   * Script: stack is A,B,C (A on top). T1 begins a pop and is descheduled holding (A, B). T2 pops
   * A, pops B, then pushes the recycled node A back. T1 resumes and tries its CAS.
   */
  public static Outcome naive() {
    var s = new NaiveStack();
    Node c = new Node("C"), b = new Node("B"), a = new Node("A");
    s.push(c);
    s.push(b);
    s.push(a);

    Node[] t1Saw = s.beginPop(); // T1 saw top=A, next=B ... then is descheduled

    Node poppedA = s.pop(); // T2
    s.pop(); // T2 pops B; B is now gone for good
    s.push(poppedA); // T2 recycles the very same node A; A.next is now C

    boolean ok = s.finishPop(t1Saw); // T1 resumes: top is A again, so CAS succeeds - wrongly
    return new Outcome(ok, s.contents());
  }

  /** Same script, with stamps: T1's CAS must fail and the stack stays correct. */
  public static Outcome stamped() {
    var s = new StampedStack();
    Node c = new Node("C"), b = new Node("B"), a = new Node("A");
    s.push(c);
    s.push(b);
    s.push(a);

    Object[] t1Saw = s.beginPop();

    Node poppedA = s.pop();
    s.pop();
    s.push(poppedA);

    boolean ok = s.finishPop(t1Saw);
    return new Outcome(ok, s.contents());
  }

  public static void main(String[] args) {
    System.out.println(
        "naive  : stale CAS succeeded="
            + naive().staleCasSucceeded()
            + " stack="
            + naive().stackAfter());
    System.out.println(
        "stamped: stale CAS succeeded="
            + stamped().staleCasSucceeded()
            + " stack="
            + stamped().stackAfter());
  }
}
