# Evidence for the language spec: javac diagnostics and class files

**Phase:** language · **Runnable:** [`InMemoryCompiler`](../../language-spec-lab/src/main/java/dev/sevenrungs/speclab/InMemoryCompiler.java), [`ClassFileEvidence`](../../language-spec-lab/src/main/java/dev/sevenrungs/speclab/ClassFileEvidence.java)

1. **Mental model** — don't *claim* what the JLS says javac does; ask javac. Compile a snippet in
   memory and read the stable diagnostic **code** (e.g. `compiler.err.not.exhaustive`); parse the
   emitted bytes with the ClassFile API and read the structure the JVMS says must be there.
2. **Where it lives** — `javax.tools.JavaCompiler` + `Diagnostic.getCode()`; `java.lang.classfile`
   (JEP 484, final in JDK 24).
3. **Observe it** — `mvn -q -pl language-spec-lab test`. What the tests prove:

   | Claim | Evidence |
   |---|---|
   | reading an unassigned local is an error (JLS ch. 16) | `compiler.err.var.might.not.have.been.initialized` |
   | a sealed switch needs no `default`, and breaks if a case is missing (JLS 14.11.1.1) | compiles; then `compiler.err.not.exhaustive` |
   | a record is a final class extending `Record` | `Record` attribute, `ObjectMethods` bootstrap for `equals/hashCode/toString` |
   | an enum is an enum-flagged class | `ACC_ENUM`, synthetic `$VALUES`, `values`/`valueOf` |
   | sealed types list their permits | `PermittedSubclasses` attribute |
   | lambdas, string `+`, pattern `switch` are `invokedynamic` | bootstraps `LambdaMetafactory.metafactory`, `StringConcatFactory.makeConcatWithConstants`, `SwitchBootstraps.typeSwitch` |
   | private access across a nest needs no bridge (JEP 181) | `NestMembers`/`NestHost`; no `access$` methods |
   | branching code carries a `StackMapTable` (JVMS 4.10.1) | present on the method's `Code` |
   | generics are erased; the cast moves to the use site | `checkcast String` at `l.get(0)`; `ClassCastException` there, not at `add` |

4. **Break it** — add a permitted subclass without updating a `switch`, and the build fails: that
   is what makes sealed hierarchies safe to extend.
5. **Version notes** — before JDK 11 nested private access used generated `access$000` bridges;
   before JDK 9 string `+` compiled to `StringBuilder` chains.
6. **Pitfalls** — assert structure the spec requires, not javac's wording or exact bytecode, which
   change between releases. Overload resolution and operand evaluation order are covered as plain
   executable puzzles ([`JlsPuzzlesTest`](../../language-spec-lab/src/test/java/dev/sevenrungs/speclab/JlsPuzzlesTest.java)).
7. **Portability** — in-memory compilation touches no files and no external tools; identical on
   every OS.
