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

Reference run at [`17ff4a8`](results/) on an Apple M1 Pro (macOS): JDK 21.0.13, Scala Native 0.5.13, Node.js
22.23.5; 1 fork, 3×1 s warmup, 5×1 s measurement. Average time per operation:

| Benchmark | JVM | Native | JS |
|---|---:|---:|---:|
| `decode nested` | 0.39 µs | 1.05 µs | 1.57 µs |
| `encode nested` | 0.21 µs | 0.70 µs | 2.22 µs |
| `decode large` (10,000 accounts) | 3.75 ms | 11.8 ms | 18.8 ms |
| `encode large` (10,000 accounts) | 2.00 ms | 4.76 ms | 64.8 ms |
| `decodeInvalid` (error path) | 1.5 µs | 151 µs | 9.9 µs |
| `readArrayWhole`, 1,000 items | 345 µs | 677 µs | 1,159 µs |
| `writeArrayWhole`, 1,000 items | 190 µs | 357 µs | 484 µs |
| `toJsonString`, 1,000 items | 217 µs | 564 µs | 1,443 µs |

Native is usually 1.6–3.5× slower than the JVM. JS is 2–5× slower, except for `toJson()` to a `String`, which is
6–32× slower while writing to a stream stays about 2.5× slower. The error path on Native (`decodeInvalid`, which
throws `ParsingException`) is about 100× slower than on the JVM.

To check a change for regressions, benchmark it against a base commit on the same machine (the platform defaults
to `jvm`):

```sh
scala-cli scripts/bench.scala -- compare main
scala-cli scripts/bench.scala -- compare main --platform native 'TupsonIoBenchmark'
```
