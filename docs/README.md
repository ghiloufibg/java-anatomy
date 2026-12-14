# Documentation map

Start here. The per-phase READMEs teach each phase in order; this folder is the layer on top that
lets you look things up.

| I want to… | Read |
|---|---|
| find which class demonstrates a concept, and where its primary source is | [knowledge-map.md](knowledge-map.md) |
| understand one internal in depth (mental model → observe it → break it) | the cards below |
| look up a term (safepoint, TLAB, LP64, …) | [glossary.md](glossary.md) |
| know what "runs on every OS" means here and how it is enforced | [portability.md](portability.md) |
| see why a structural decision was made | [adr/](adr/) |
| find the JEPs, specs and source files the phases cite | [reading-list.md](reading-list.md) |
| read about things that cannot run portably (other CPUs, Linux kernel, building OpenJDK) | [field-notes/](field-notes/README.md) |

## Concept cards

| Card | Phase |
|---|---|
| [VarHandle access modes](concepts/varhandle-access-modes.md) | 1 |
| [False sharing](concepts/false-sharing.md) | 1 |
| [Lock-free structures and the ABA problem](concepts/lock-free-and-aba.md) | 1 |
| [What runs a virtual thread](concepts/virtual-thread-scheduler.md) | 1 |
| [Watching the JIT with JFR events](concepts/jit-tiers-via-jfr.md) | 2 |
| [Thread-local allocation buffers (TLABs)](concepts/tlab.md) | 2 |
| [Class-Data Sharing (CDS / AppCDS)](concepts/class-data-sharing.md) | 2 |
| [Class initialization and its deadlock](concepts/class-initialization.md) | 2 |
| [Reference strengths, queues and Cleaner](concepts/reference-kinds.md) | 2 |
| [Where JVM memory goes besides the heap](concepts/native-memory-and-metaspace.md) | 2 |
| [Reading a GC log: one question, four grammars](concepts/gc-log-grammars.md) | 2 |
| [size_t is not long](concepts/size-t-is-not-long.md) | 3 |
| [SIMD width is a property of the machine](concepts/simd-width.md) | 4 |
| [Evidence for the language spec: javac diagnostics and class files](concepts/jls-evidence.md) | language |
| [Collection and String internals](concepts/collection-internals.md) | library |
| [Container ergonomics](concepts/container-ergonomics.md) | 6 |
| [Diagnosing a running JVM with only the JDK](concepts/production-diagnostics.md) | 6 |
| [Locale and charset: the invisible host dependence](concepts/locale-and-charset.md) | all |

Cards follow [the template](concepts/_template.md). A card must name a runnable class or say
"reading only"; links in this folder are checked by `build-guards` (`DocsLinksTest`), so a moved
or renamed class fails the build instead of rotting silently.

## Decision records

- [0001 One portable tier](adr/0001-one-portable-tier.md)
- [0002 Field notes are reading-only](adr/0002-field-notes-are-reading-only.md)
- [0003 Observe internals through reflection and JFR; assert only invariants](adr/0003-observe-internals-by-reflection-and-events.md)
- [0004 One helper for starting child JVMs](adr/0004-shared-child-jvm-helper.md)
- [0005 Decisions settled with the owner](adr/0005-settled-decisions.md)
