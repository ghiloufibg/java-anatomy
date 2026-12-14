# Language spec lab — JLS puzzles with executable evidence

Each claim about the Java language is proven one of three ways, with no external tools and no files:

1. **by running code** (`JlsPuzzlesTest`): overload resolution prefers widening over boxing over
   varargs (JLS 15.12.2); operands are evaluated left to right (15.7); constant expressions are
   interned (15.29); integer division truncates toward zero and `%` follows the dividend (15.17);
   heap pollution surfaces at the use site, not where the bad value was added (4.6, 5.1.6);
2. **by asking javac** (`InMemoryCompiler`): the stable diagnostic *code* for definite assignment
   (JLS ch. 16) and for a non-exhaustive sealed `switch` (14.11.1.1);
3. **by parsing the emitted class file** with the ClassFile API (`ClassFileEvidence`): records,
   enums, sealed hierarchies, lambdas, string concatenation and pattern `switch` as `invokedynamic`,
   nestmates, `StackMapTable`, and the `checkcast` that erasure moves to the use site.

```
mvn -q -pl language-spec-lab test
```

See [the concept card](../docs/concepts/jls-evidence.md) for the table of claims and evidence.

Rule of thumb used throughout: assert the structure the spec *requires*, not javac's wording or the
exact bytecode, which change between releases.
