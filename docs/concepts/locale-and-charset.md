# Locale and charset: the invisible host dependence

**Phase:** all · **Runnable:** [`PlatformScan`](../../build-guards/src/main/java/dev/sevenrungs/guards/PlatformScan.java) (the guard), [`FlightDeckSmokeTest`](../../production-jvm-engineering/src/test/java/dev/sevenrungs/productionjvm/FlightDeckSmokeTest.java) (where it bit)

1. **Mental model** — `String.format`, `printf`, `new String(bytes)` and `getBytes()` silently
   consult the machine's default locale and charset. Same code, different output per host.
2. **Where it lives** — `java.util.Formatter` (uses the default `Locale.FORMAT`), `Charset.defaultCharset()`.
   Since JDK 18 (JEP 400) the default charset is UTF-8 for most uses, but the *locale* is still
   per-machine, and APIs such as `Console`/`System.out` encoding follow other settings.
3. **Observe it** — run `FlightDeckSmokeTest`'s service under a comma-decimal locale: the line
   `allocRateBytesPerSecond=6874258,2` appears, and a regex expecting `[\d.]+` no longer matches.
4. **Break it** — that is exactly what happened: the test had been skipped on this machine, so
   the bug stayed hidden until the skip was removed, then failed with "expected a FLIGHTDECK metrics
   line". Fixed with `Locale.ROOT`.
5. **Version notes** — JEP 400 (UTF-8 by default) removed most charset variance; locale variance
   remains.
6. **Pitfalls** — output meant for machines (parsed by a test, a log shipper, a CSV) must use
   `Locale.ROOT`; output meant for people may use the user's locale deliberately.
6b. **The `formatted` blind spot** — `"%.1f MB".formatted(x)` is just as locale-dependent as `printf`, but a rule that looks for `%` *after* the call's `(` never sees it (the `%` is in the receiver). The guard first missed ten such calls in code merged from another contributor, one of which made `FootprintComparisonTest` throw `NumberFormatException` on `"443,67"`. `String.formatted` has no `Locale` overload, so the guard now bans it: use `String.format(Locale.ROOT, ...)`.
7. **Portability** — `build-guards` rules `locale-format` and `default-charset` reject unqualified
   calls (including calls split across lines) so this cannot return.
