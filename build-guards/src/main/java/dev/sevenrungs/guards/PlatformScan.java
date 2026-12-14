package dev.sevenrungs.guards;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Line-based detector for platform-dependent constructs. The repo's rule: code may observe the host
 * (print it) but must never branch on it or require it - no OS paths, native library file names,
 * shells, C toolchains, or skipped tests.
 */
public final class PlatformScan {

  /** One rule: a name, a pattern, and why it is banned. */
  public record Rule(String id, Pattern pattern, String why, boolean wholeFile) {
    Rule(String id, Pattern pattern, String why) {
      this(id, pattern, why, false);
    }
  }

  /** One hit. */
  public record Violation(String file, int line, String ruleId, String text) {
    @Override
    public String toString() {
      return file + ":" + line + " [" + ruleId + "] " + text.strip();
    }
  }

  private static Rule rule(String id, String regex, String why) {
    return new Rule(id, Pattern.compile(regex), why);
  }

  /** Like {@link #rule} but matched against the whole file, so a call may span several lines. */
  private static Rule wholeFileRule(String id, String regex, String why) {
    return new Rule(id, Pattern.compile(regex), why, true);
  }

  /** Rules for Java sources and pom.xml files. */
  public static final List<Rule> SOURCE_RULES =
      List.of(
          rule(
              "os-path",
              "\"/(proc|sys|dev|tmp|etc|usr|var|bin|opt|home)(/|\")",
              "absolute POSIX path literal"),
          rule(
              "native-lib",
              "\\.(so|dll|dylib)(\\.\\d+)?\"|include/linux",
              "OS-specific native library name or header dir"),
          rule(
              "shell",
              "\"(bash|sh|cmd|cmd\\.exe|powershell|pwsh|zsh)\""
                  + "|<executable>\\s*(sh|bash|cmd|gcc|cc)\\s*<",
              "shell or C toolchain invocation"),
          rule("c-toolchain", "\\bgcc\\b|-lz\\b", "C toolchain / native library link"),
          rule(
              "host-branch",
              "os\\.name|os\\.arch|File\\.separator|\\bisWindows\\b|\\bisLinux\\b",
              "branching on the host OS/arch"),
          rule(
              "native-load",
              "System\\.load(Library)?\\(",
              "loading a platform-specific native library"),
          rule(
              "skip",
              "Assumptions|assumeTrue|assumeFalse|@Disabled|@EnabledOn|@DisabledOn"
                  + "|@EnabledIf|@DisabledIf",
              "a skipped test is a green build that proved nothing"),
          wholeFileRule(
              "locale-format",
              "\\b(printf|format)\\(\\s*+(?!Locale\\b)(?=[^;]*%)",
              "formats numbers with the host's default locale (1.5 vs 1,5); pass Locale.ROOT"),
          // String.formatted has no Locale overload, and its '%' sits in the receiver literal
          // BEFORE the call, so the rule above cannot see it: ban the method outright.
          rule(
              "formatted-no-locale",
              "\\.formatted\\(",
              "String.formatted always uses the default locale; use String.format(Locale.ROOT, ...)"),
          wholeFileRule(
              "default-charset",
              "\\.getBytes\\(\\)"
                  + "|new String\\((?!\\s*\")(?:[^(),]|\\([^()]*\\))*\\)"
                  + "|new (?:InputStreamReader|OutputStreamWriter|PrintStream)"
                  + "\\((?:[^(),]|\\([^()]*\\))*\\)",
              "uses the host's default charset; name StandardCharsets explicitly"),
          rule(
              "path-java",
              "<executable>\\s*java\\s*</executable>",
              "resolves java from PATH, which can differ from the JDK running Maven"));

  /** Rules for README/Markdown command snippets. */
  public static final List<Rule> DOC_RULES =
      List.of(
          rule("doc-posix-path", "(^|[\\s=:'\"])/(tmp|dev|proc|sys)/", "POSIX path in a command"),
          rule("doc-shell-subst", "\\$\\(|~/\\.m2", "POSIX shell substitution"),
          rule("doc-continuation", "\\\\\\s*$", "backslash line continuation"),
          rule("doc-env", "^\\s*(export |[A-Z_]+=\\$)", "POSIX environment assignment"));

  /** A line carrying this marker (followed by a reason) is exempt from every rule. */
  public static final String EXEMPT_MARKER = "platform-ok:";

  private PlatformScan() {}

  public static List<Violation> scan(String file, List<String> lines, List<Rule> rules) {
    List<Violation> out = new ArrayList<>();
    String whole = String.join("\n", lines);
    for (Rule r : rules) {
      if (r.wholeFile()) {
        var m = r.pattern().matcher(whole);
        while (m.find()) {
          int line = 1;
          for (int i = 0; i < m.start(); i++) if (whole.charAt(i) == '\n') line++;
          if (!lines.get(line - 1).contains(EXEMPT_MARKER)) {
            out.add(new Violation(file, line, r.id(), lines.get(line - 1)));
          }
        }
        continue;
      }
      for (int i = 0; i < lines.size(); i++) {
        if (r.pattern().matcher(lines.get(i)).find() && !lines.get(i).contains(EXEMPT_MARKER)) {
          out.add(new Violation(file, i + 1, r.id(), lines.get(i)));
        }
      }
    }
    return out;
  }
}
