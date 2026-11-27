# Tupson JMH benchmarks

This JVM module benchmarks the current Tupson sources. Run from the repository root with Deder early-access.

```sh
deder exec -m benchmarks-jmh -t jmhList
deder exec -m benchmarks-jmh -t jmhRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s -jvmArgsAppend -Xmx512m -prof gc 'Tupson(Feature|Io)Benchmark'
```

`TupsonFeatureBenchmark` covers typed products, defaults, collections, escaped
strings, tagged sums, unions, named tuples, and dynamic JSON. Each operation
processes one complete payload. Use `-p scenario=nested,union` with
`TupsonFeatureBenchmark` for a narrower run.

`TupsonIoBenchmark` measures stream output to a counting sink and decoding a
document with several validation errors. Compare average time in µs/op and
`gc.alloc.rate.norm` in B/op.

## Results and regressions

Past results live in [`results/`](results/).

To check a change for regressions, benchmark it against a base commit on the same machine:

```sh
scala-cli scripts/bench.scala -- compare main
```
