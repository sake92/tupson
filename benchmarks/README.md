# Tupson benchmarks

The JMH-style benchmarks in `src/` measure the current Tupson sources on the JVM, Scala Native and Scala.js, with
[SMH](https://github.com/WojciechMazur/scala-microbench-harness) through Deder's `microbench` plugin. Run them from
the repository root with Deder early-access.

| Module | Platform |
|---|---|
| `benchmarks-jvm` | JVM |
| `benchmarks-native` | Scala Native, full LTO release build |
| `benchmarks-js` | Scala.js, full-linked, run with `node` |

```sh
deder exec -m benchmarks-jvm -t microbenchList
deder exec -m benchmarks-jvm -t microbenchRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s 'Tupson(Feature|Io)Benchmark'
deder exec -m benchmarks-native -t microbenchRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s 'Tupson(Feature|Io)Benchmark'
deder exec -m benchmarks-js -t microbenchRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s 'Tupson(Feature|Io)Benchmark'
```

Arguments after `--` are JMH options on every platform, including `-rf json -rff results.json`. SMH has no
profilers (`-prof`), so there are no allocation numbers. The JS module needs `node` on the `PATH`.

Every source must compile on all three platforms. SMH also needs benchmark methods to return a concrete type
(`AnyRef`, not `Any`) and benchmark classes to be top-level and not `private`. The benchmark modules compile without
`-Xcheck-macros`, because SMH's harness macro fails that check.

`TupsonFeatureBenchmark` covers typed products, defaults, collections, escaped
strings, tagged sums, unions, named tuples, and dynamic JSON. Each operation
processes one complete payload. Use `-p scenario=nested,union` with
`TupsonFeatureBenchmark` for a narrower run.

`TupsonIoBenchmark` measures `writeJson` to a counting stream and `toJson()` for an
HttpArena-shaped payload of 1, 50 and 1,000 items, and the error path: decoding a
document with several validation errors into a `ParsingException`. Compare average
time in µs/op.

## Results and regressions

Past results live in [`results/`](results/).

Streaming at 1,000 items, measured with upstream JMH and `-prof gc` before the switch to SMH ([`18ec525`](results/2026-11-27-18ec525-jdk21.json), JDK 21, i7-1165G7):

| Operation | Time | Allocated |
|---|---:|---:|
| Read array, whole: `in.parseJson[Seq[A]]` | 533 µs | 447 KB |
| Read array, iterator: `in.parseJsonArray[A]` | 579 µs | 600 KB |
| Read array, jsoniter callback: `scanJsonArrayFromStream` | 552 µs | 576 KB |
| Read NDJSON, iterator: `in.parseJsonLines[A]` | 572 µs | 600 KB |
| Write array, whole: `seq.writeJson(out)` | 249 µs | 17 KB |
| Write array, streaming: `values.writeJsonArray(out)` | 251 µs | 17 KB |
| Write NDJSON, streaming: `values.writeJsonLines(out)` | 245 µs | 65 KB |
| Write NDJSON, loop of `writeJson` + `\n` | 270 µs | 1,104 KB |

Allocation is the total per call. Streaming keeps only one value in memory at a time, which these numbers don't show.

To check a change for regressions, benchmark it against a base commit on the same machine (the platform defaults
to `jvm`):

```sh
scala-cli scripts/bench.scala -- compare main
scala-cli scripts/bench.scala -- compare main --platform native 'TupsonIoBenchmark'
```
