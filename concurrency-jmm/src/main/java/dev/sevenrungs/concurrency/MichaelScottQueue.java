package dev.sevenrungs.concurrency;

import java.util.concurrent.atomic.AtomicReference;

/**
 * The Michael-Scott non-blocking FIFO queue (PODC 1996), the algorithm behind {@code
 * ConcurrentLinkedQueue}.
 *
 * <p>Two ideas make it lock-free:
 *
 * <ol>
 *   <li>A permanent dummy node, so {@code head} and {@code tail} are never null and enqueue and
 *       dequeue touch different ends.
 *   <li><b>Helping.</b> Enqueue is two CAS steps (link the new node after the last node, then swing
 *       {@code tail}). A thread that finds {@code tail} lagging finishes the other thread's second
 *       step instead of waiting, so no thread's stall can block the others.
 * </ol>
 *
 * <p>ABA is not a problem here: nodes are never reused (the GC reclaims them only when
 * unreachable), which is the contrast with {@link AbaDemo}.
 */
public final class MichaelScottQueue<T> {

  private static final class Node<T> {
    final T value;
    final AtomicReference<Node<T>> next = new AtomicReference<>();

    Node(T value) {
      this.value = value;
    }
  }

  private final AtomicReference<Node<T>> head;
  private final AtomicReference<Node<T>> tail;

  public MichaelScottQueue() {
    Node<T> dummy = new Node<>(null);
    head = new AtomicReference<>(dummy);
    tail = new AtomicReference<>(dummy);
  }

  public void enqueue(T value) {
    if (value == null) throw new NullPointerException("null elements are not supported");
    Node<T> node = new Node<>(value);
    while (true) {
      Node<T> last = tail.get();
      Node<T> next = last.next.get();
      if (last != tail.get()) continue; // tail moved while we looked: retry on fresh state
      if (next == null) {
        if (last.next.compareAndSet(null, node)) { // step 1: link
          tail.compareAndSet(last, node); // step 2: swing tail (may fail: someone helped)
          return;
        }
      } else {
        tail.compareAndSet(last, next); // helping: tail lags, advance it for the other thread
      }
    }
  }

  /** Removes and returns the oldest element, or {@code null} if the queue is empty. */
  public T dequeue() {
    while (true) {
      Node<T> first = head.get();
      Node<T> last = tail.get();
      Node<T> next = first.next.get();
      if (first != head.get()) continue;
      if (next == null) return null; // empty
      if (first == last) {
        tail.compareAndSet(last, next); // tail lags behind a linked node: help, then retry
      } else if (head.compareAndSet(first, next)) {
        return next.value; // next becomes the new dummy
      }
    }
  }
}
