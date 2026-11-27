# Tupson JMH benchmarks

This JVM module benchmarks the current Tupson sources. Run from the repository root with Deder early-access.

```sh
deder exec -m benchmarks-jmh -t jmhList
deder exec -m benchmarks-jmh -t jmhRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s -prof gc 'Tupson(Feature|Io)Benchmark'
```

`TupsonFeatureBenchmark` covers typed products, defaults, collections, escaped
strings, tagged sums, unions, named tuples, and dynamic JSON. Each operation
processes one complete payload. Use `-p scenario=nested,union` with
`TupsonFeatureBenchmark` for a narrower run.

`TupsonIoBenchmark` measures `writeJson` to a counting stream and `toJson()` for an
HttpArena-shaped payload of 1, 50 and 1,000 items, and the error path: decoding a
document with several validation errors into a `ParsingException`. Compare average
time in µs/op and `gc.alloc.rate.norm` in B/op.

## Results and regressions

Past results live in [`results/`](results/).

Streaming at 1,000 items ([`18ec525`](results/2026-11-27-18ec525-jdk21.json), JDK 21, i7-1165G7):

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

To check a change for regressions, benchmark it against a base commit on the same machine:

```sh
scala-cli scripts/bench.scala -- compare main
```
