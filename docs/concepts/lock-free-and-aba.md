# Lock-free structures and the ABA problem

**Phase:** 1 · **Runnable:** [`MichaelScottQueue`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/MichaelScottQueue.java), [`AbaDemo`](../../concurrency-jmm/src/main/java/dev/sevenrungs/concurrency/AbaDemo.java)

1. **Mental model** — a CAS answers "is this still the value I saw?", not "has anything happened
   since?". Lock-free code is safe only if equal values always mean "same state". When memory is
   *reused*, equal no longer means unchanged: that is ABA.
2. **Where it lives** — Michael & Scott, "Simple, Fast, and Practical Non-Blocking and Blocking
   Concurrent Queue Algorithms" (PODC 1996); `java.util.concurrent.ConcurrentLinkedQueue` is built
   on it. `AtomicStampedReference` is the standard version-stamp fix.
3. **Observe it** — `mvn -q -pl concurrency-jmm compile exec:exec -Dexec.mainClass=dev.sevenrungs.concurrency.AbaDemo`:
   ```
   naive  : stale CAS succeeded=true  stack=[B, C]
   stamped: stale CAS succeeded=false stack=[A, C]
   ```
4. **Break it** — the interleaving is scripted by hand, so it is deterministic (no timing, no
   luck): thread 1 reads top=A,next=B and stalls; thread 2 pops A, pops B, pushes the *same node* A
   back; thread 1's CAS succeeds because top is A again. Result: the already-popped B is back as
   top and the live element A is gone. (My first prediction was that C would be lost; running it
   showed B's stale `next` still points at C, so C survives by luck. The test asserts what happened.)
5. **Version notes** — none; the algorithms predate the JMM and are unchanged.
6. **Pitfalls** — on a garbage-collected heap ABA needs node *reuse*; plain `new Node` per push
   cannot trigger it, which is why `MichaelScottQueue` allocates fresh nodes. Pooling nodes to "save
   allocations" re-introduces the bug. The queue's other subtlety is *helping*: a thread that finds
   `tail` lagging advances it for the stalled enqueuer, which is what makes it lock-free rather than
   merely non-blocking in the common case.
7. **Portability** — correctness is guaranteed by the JMM on every CPU. The concurrent tests assert
   conservation (nothing lost, nothing duplicated) and per-producer FIFO order, never timings.
