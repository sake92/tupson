# Copilot instructions for `tupson`

## Working agreements

- **Never commit specs, plans, or design docs to the repo.** They live in `docs/superpowers/plans/` (gitignored) and stay out of git. Only code, tests, and published docs (`docs/content/`) get committed.
- **Keep binary and source compatibility with the last release** for every published module (`tupson`, `tupson-config`, `tupson-sttp`). Don't change or remove public signatures: adding a parameter, even one with a default, removes the old method from the bytecode. Add an overload instead and keep the old one as a `@deprecated` forwarder. Run `deder exec -t mimaReportBinaryIssues` after changing public API. MiMa doesn't check `private[tupson]` members, but code that `derives JsonRW` and inlined helpers generate in users' classes calls many of them (`JsonRWProduct.missingField`, `TupsonReader.skipValue`, `DecodeContext`, the codec classes' constructors, compiler-generated `inline$...` accessors and `$default$N` getters): treat anything generated code reaches as public ABI too. `bincompat-test` catches breaks there (see below). See the [binary compatibility guide](https://github.com/jatcwang/binary-compatibility-guide) for which changes are safe (e.g. case classes, traits, sealed hierarchies). `@unroll` would generate those forwarders automatically, but neither version is usable yet: the [com-lihaoyi/unroll](https://github.com/com-lihaoyi/unroll) compiler plugin is published per full Scala version and has no build for 3.9.0 (the newest is 3.8.1), and the built-in `scala.annotation.unroll` is still experimental in Scala 3.9 (SIP-61), so using it would make Tupson's API experimental for its users. Write forwarders by hand until one of them works.
- **Versions follow `early-semver`** (published in the POMs, sbt enforces it): before 1.0, compatible releases bump the patch (0.37.0 -> 0.37.1), also when they add features. Bump the minor (0.38.0) only for breaking changes.
- **When a change can't stay compatible, say so explicitly to the user before making it**: what breaks, why it can't be avoided, and what the MiMa output says. Never add a `ProblemFilter` to silence MiMa unless the user has approved that break; such breaks go under `## ⚠️ Breaking changes` in the release notes.
- **Create git worktrees under `.worktrees/`** in the repo root (gitignored), e.g. `git worktree add -b my-branch .worktrees/my-branch main`. Never put them next to the repo.

## Build, test, and lint commands

This repository uses **Deder** (`deder.pkl`) for contributor workflows.
The versions of Deder and its plugins are in `PklProject`; after changing them run any `deder` command and commit `PklProject.deps.json` too.

- Install Deder: `brew install sake92/tap/deder`
- Compile everything: `deder exec -t compile`
- Run the full test matrix (JVM, Scala.js, Scala Native, for `tupson`, `tupson-config`, and `tupson-sttp`): `deder exec -t test`
- Run one JVM suite: `deder exec -m tupson-jvm-test-3.9.0 -t test ba.sake.tupson.ScalarSuite`
- Run one JVM test: `deder exec -m tupson-jvm-test-3.9.0 -t test 'ba.sake.tupson.ScalarSuite#parse primitives'`
- Fast JVM-only loop: `deder exec -m tupson-jvm-test-3.9.0 -t testInMemory`
- Check binary compatibility against the last release (MiMa, every published module on JVM/JS/Native): `deder exec -t mimaReportBinaryIssues`.
- Check that code compiled against the last release still runs, derived codecs included (which MiMa can't see): `deder exec -m bincompat-test -t test`. `bincompat/fixtures` is compiled against the release alone (`compileOnlyDeps`), and `bincompat-test` runs it with the current Tupson. It only uses API the release had; add a check there when a release adds a derivation feature.
- After each release, bump `versions.tupsonPrevious` in `deder.pkl`: the baseline for both MiMa and `bincompat-test`.
- Check rewrite/lint rules: `deder exec -t fixCheck`
- Apply rewrites: `deder exec -t fix`
- Format sources: `deder exec -t runMvnApp fmt`
- Publish locally for downstream testing: `deder exec -t publishLocal`
- Run examples: `deder exec -m examples -t runMain parse` (swap `parse` for `write`, `roundtrip`, `backwards`, or `sttpExample`)
- Run benchmarks (shared sources in `benchmarks/tupson/src`, SMH via the `microbench` plugin): `deder exec -m benchmarks-jvm -t microbenchRun -- ...` (or `benchmarks-native` / `benchmarks-js`). Compare against a base commit with `scala-cli scripts/bench.scala -- compare main [--platform jvm|native|js]`. Tupson against other libraries: `deder exec -m benchmarks-comparison -t microbenchRun -- ...` (sources in `benchmarks/comparison/src`, reusing the `comparison` adapters).
- Release: `./scripts/release.sh <version>`
- If you change docs, the site is built with Flatmark: `flatmark build -i docs`

## High-level architecture

- `deder.pkl` is the build/source-of-truth for module structure. The main `tupson` library is cross-built to **JVM**, **Scala.js**, and **Scala Native**, with matching generated test modules per platform. `tupson-config` and `tupson-sttp` are cross-built the same way as `tupson` (JVM/JS/Native), depending on the corresponding platform build of `tupson` plus the sttp client4 `core`/`json-common` artifacts.
- `tupson/src/ba/sake/tupson/package.scala` is the public entry point. It exposes the `toJson` / `parseJson` extension methods, exception types, and the `@discriminator` annotation used for sum-type encoding.
- `tupson/src/ba/sake/tupson/JsonRW.scala` is the core of the library. `JsonRW[T]` is a combined writer/parser typeclass, and its companion owns the built-in givens plus macro derivation for product types, sum types, enums, and union types.
- Derived parsing is not just field decoding: it also handles missing-key behavior. The generated parser first looks for the JSON field, then constructor default arguments, then `JsonRW.default`, and otherwise accumulates `ParseError`s into a `ParsingException`.
- `tupson/src/ba/sake/tupson/instances.scala` contains lower-priority/shared instances and helpers that should not outrank the main givens in `JsonRW.scala` during implicit search. That file also owns path-preserving error aggregation for sequences.
- `tupson-config/src/ba/sake/tupson/config/package.scala` adapts [sconfig](https://github.com/ekrich/sconfig) (the cross-platform Scala port of Typesafe Config, package `org.ekrich.config`) by rendering `Config` to JSON, normalizing numeric-looking strings, then delegating back into Tupson parsing with `parseJson[T]`.
- `tupson-sttp/src/ba/sake/sttp/tupson/package.scala` exposes the sttp client4 integration: a `SttpTupsonApi` trait (extended by the `ba.sake.sttp.tupson` package object) providing `asJson` request bodies plus the `asJson`/`asJsonOrFail`/`asJsonAlways`/`asJsonEither`/`asJsonEitherOrFail` response handlers, backed by `JsonRW`. All dependency and platform versions (sttp client4, Scala.js, Scala Native, ...) live in the shared `versions` object at the top of `deder.pkl`, so core and sttp stay aligned. sttp Native artifacts link against the system `libidn2` library, so CI installs `libidn2-dev` before native tests. The integration lives in the `ba.sake.sttp.tupson` package (mirroring sttp's own `sttp.client4.<format>` layout, but in our own namespace) so that a future sibling integration, e.g. `ba.sake.sttp.yaml`, can coexist. Because the leaf package sits inside the `ba.sake.sttp` tree, internal sources there must reference sttp types via the `_root_.` prefix (e.g. `_root_.sttp.client4.*`); consumers are unaffected: `import ba.sake.tupson.*`, `import ba.sake.sttp.tupson.*` and `import sttp.client4.*` coexist.
- `examples/` shows the intended public API shape. `docs/` is the published documentation site and the quickstart source of truth for consumer setup.

## Key conventions

- Prefer `derives JsonRW` on case classes and enums. Add a manual `given JsonRW[...]` only when derivation is not enough.
- `-Yretain-trees` is not needed since 0.33.0: derived parsing reads constructor defaults by calling the compiler-generated `<init>$default$N` getters on the companion (see `JsonRWProduct.scala`), not from retained trees. Versions before 0.33.0 required it.
- Sum types use `@type` as the default discriminator field. Override it with `@discriminator("...")`; tests rely on that behavior.
- Preserve Tupson's path-aware error style: parsing starts at `$`, nested keys append to that path, and multi-field failures are reported as aggregated `ParseError`s inside `ParsingException`.
- Examples and tests use `import ba.sake.tupson.{*, given}` so extension methods and givens are both in scope. Follow that style in new examples/tests unless there is a reason not to.
- `tupson-config` tests: `test/src` (`ParseSuite`) runs on every platform and builds configs with `ConfigFactory.parseString`; `test/src-jvm` (`LoadSuite`) covers `ConfigFactory.load` from classpath resources plus system property / env var overrides, which only exist on the JVM. The JVM tests depend on build-time JVM/test environment setup from `deder.pkl` (`-Dconfig.override_with_env_vars=true` and `CONFIG_FORCE_envvar_port`). Keep those assumptions in mind when changing config parsing behavior or tests.
- `Option.None` serializes as JSON `null`, and parsing JSON `null` produces `None`; this differs from an absent object field, which follows the derived missing-field default rules.
- Union alternatives are parsed left to right, while writing uses the runtime type. Generic ADTs derive, but true GADT case refinements require manual codecs.
