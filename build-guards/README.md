# build-guards — no platform-dependent code, enforced

The first module in the build. `RepoSourcesArePortableTest` scans every other module's Java sources,
poms and READMEs with `PlatformScan` and fails the build on:

- OS path literals (`/tmp`, `/dev`, `/proc`, ...), native-library file names, `include/linux`;
- shells and C toolchains (`sh`, `bash`, `cmd`, `gcc`, `-lz`), `System.load`;
- branching on `os.name`/`os.arch`, `File.separator`;
- skipped tests (`Assumptions`, `@Disabled`, `@EnabledOnOs`, ...);
- `printf`/`String.format` without a `Locale`, and **any** `.formatted(...)` (it has no `Locale`
  overload, and its `%` sits in the receiver literal before the call, which the printf rule cannot
  see - a gap found when merging code written without these guards); default-charset constructors;
  all including calls split across lines;
- `<executable>java</executable>` (resolves from `PATH`);
- in READMEs: POSIX-only commands (`$(...)`, backslash continuations, `export`);
- any C source file.

`PlatformScanTest` proves each rule fires and that portable code is left alone. `DocsLinksTest`
fails the build if a relative link under `docs/` is broken.

A line that genuinely must break a rule carries `platform-ok: <reason>` (currently two uses:
ByteBuddy's class-file `getBytes()`, and printing `os.name`/`os.arch` for context). Code may
*observe* the host; it may never branch on it or require it. See
[portability](../docs/portability.md).
