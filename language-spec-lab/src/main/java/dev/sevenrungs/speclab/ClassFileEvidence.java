package dev.sevenrungs.speclab;

// Reads a compiled class with the ClassFile API (JEP 484, java.lang.classfile) and reports the
// structural facts the JLS/JVMS promise: access flags, superclass, class-level attributes (Record,
// PermittedSubclasses, NestHost, ...) and which bootstrap methods its invokedynamic call sites use.
import java.lang.classfile.Attribute;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.InvokeDynamicInstruction;
import java.lang.classfile.instruction.TypeCheckInstruction;
import java.lang.reflect.AccessFlag;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class ClassFileEvidence {

  /** What a class file says about itself. */
  public record Facts(
      Set<AccessFlag> flags,
      String superClass,
      Set<String> classAttributes,
      Set<String> bootstrapMethods,
      Set<String> methodAttributes,
      Set<String> checkcastTargets,
      List<String> fieldNames,
      List<String> methodNames) {}

  private ClassFileEvidence() {}

  public static Facts inspect(byte[] classBytes) {
    ClassModel model = ClassFile.of().parse(classBytes);

    Set<String> classAttrs = new LinkedHashSet<>();
    for (Attribute<?> a : model.attributes()) classAttrs.add(a.attributeName().stringValue());

    Set<String> bootstraps = new LinkedHashSet<>();
    Set<String> methodAttrs = new LinkedHashSet<>();
    Set<String> casts = new LinkedHashSet<>();
    List<String> methods = new ArrayList<>();
    for (MethodModel m : model.methods()) {
      methods.add(m.methodName().stringValue());
      for (Attribute<?> a : m.attributes()) methodAttrs.add(a.attributeName().stringValue());
      m.code().ifPresent(code -> scan(code, bootstraps, methodAttrs, casts));
    }
    List<String> fields = new ArrayList<>();
    model.fields().forEach(f -> fields.add(f.fieldName().stringValue()));

    return new Facts(
        model.flags().flags(),
        model.superclass().map(s -> s.asInternalName()).orElse("<none>"),
        classAttrs,
        bootstraps,
        methodAttrs,
        casts,
        fields,
        methods);
  }

  private static void scan(
      CodeModel code, Set<String> bootstraps, Set<String> methodAttrs, Set<String> casts) {
    for (Attribute<?> a : code.attributes()) methodAttrs.add(a.attributeName().stringValue());
    code.forEach(
        element -> {
          if (element instanceof InvokeDynamicInstruction indy) {
            bootstraps.add(
                indy.bootstrapMethod().methodName()
                    + " <- "
                    + indy.bootstrapMethod().owner().displayName());
          } else if (element instanceof TypeCheckInstruction tc
              && tc.opcode() == java.lang.classfile.Opcode.CHECKCAST) {
            casts.add(tc.type().asInternalName());
          }
        });
  }
}
