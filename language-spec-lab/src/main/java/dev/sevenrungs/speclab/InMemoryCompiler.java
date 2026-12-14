package dev.sevenrungs.speclab;

// Compiles Java source held in strings, entirely in memory, with the JDK's own javac
// (javax.tools). The point is evidence: instead of claiming "javac rejects this", ask javac and
// report its stable diagnostic code (e.g. "compiler.err.not.exhaustive"); instead of claiming "this
// compiles to invokedynamic", hand the emitted bytes to the ClassFile API.
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

public final class InMemoryCompiler {

  /** Outcome of one compilation. */
  public record Result(
      List<String> errorCodes, List<String> warningCodes, Map<String, byte[]> classes) {
    public boolean succeeded() {
      return errorCodes.isEmpty();
    }
  }

  private InMemoryCompiler() {}

  /**
   * @param sources fully-qualified class name -> source text
   * @param options extra javac options (e.g. "-Xlint:all")
   */
  public static Result compile(Map<String, String> sources, String... options) {
    JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
    if (javac == null) throw new IllegalStateException("this JVM has no javac (needs a JDK)");

    DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
    Map<String, ByteArrayOutputStream> out = new HashMap<>();
    StandardJavaFileManager std = javac.getStandardFileManager(diagnostics, Locale.ROOT, null);
    var manager =
        new ForwardingJavaFileManager<StandardJavaFileManager>(std) {
          @Override
          public JavaFileObject getJavaFileForOutput(
              Location location, String className, JavaFileObject.Kind kind, FileObject sibling) {
            return new SimpleJavaFileObject(
                URI.create("mem:///" + className.replace('.', '/') + kind.extension), kind) {
              @Override
              public OutputStream openOutputStream() throws IOException {
                return out.computeIfAbsent(className, k -> new ByteArrayOutputStream());
              }
            };
          }
        };

    List<JavaFileObject> units = new ArrayList<>();
    sources.forEach(
        (name, text) ->
            units.add(
                new SimpleJavaFileObject(
                    URI.create("mem:///" + name.replace('.', '/') + ".java"),
                    JavaFileObject.Kind.SOURCE) {
                  @Override
                  public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                    return text;
                  }
                }));

    javac.getTask(null, manager, diagnostics, List.of(options), null, units).call();

    List<String> errors = new ArrayList<>();
    List<String> warnings = new ArrayList<>();
    for (Diagnostic<? extends JavaFileObject> d : diagnostics.getDiagnostics()) {
      if (d.getKind() == Diagnostic.Kind.ERROR) errors.add(d.getCode());
      else if (d.getKind() == Diagnostic.Kind.WARNING
          || d.getKind() == Diagnostic.Kind.MANDATORY_WARNING) warnings.add(d.getCode());
    }
    Map<String, byte[]> classes = new HashMap<>();
    out.forEach((k, v) -> classes.put(k, v.toByteArray()));
    return new Result(errors, warnings, classes);
  }

  /** Convenience for a single class. */
  public static Result compile(String className, String source, String... options) {
    return compile(Map.of(className, source), options);
  }
}
