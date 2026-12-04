# Comparison benchmarks

Times Tupson against circe, jsoniter-scala, upickle, zio-json and play-json on the JVM, with
[SMH](https://github.com/WojciechMazur/scala-microbench-harness) through Deder's `microbench` plugin. Each library
is called through its adapter in [`comparison`](../../comparison/README.md): codecs derived the way its docs show,
with default settings, the same ones the behavior report uses.

```sh
deder exec -m benchmarks-comparison -t microbenchRun -- -f 2 -wi 5 -i 5 -w 1s -r 1s 'Comparison'
deder exec -m benchmarks-comparison -t microbenchRun -- -p lib=Tupson,jsoniter-scala -p scenario=users 'ComparisonBenchmark'
```

`read` parses a JSON string into the value, `write` renders the value into a string. Each library reads JSON it
wrote itself, so a sealed trait is in that library's own form (see the report's defaults table).

| Scenario | Value |
|---|---|
| `user` | `User("Amira", 30)` |
| `team` | a `Team` with a lead and 10 members |
| `users` | a `List[User]` of 1,000 |
| `pet` | `Dog("Rex", true)` as a `Pet`, a sealed trait |
| `event` | `Event(UUID, Instant, LocalDate)`, in `ComparisonTimeBenchmark` without upickle, which has no `Instant` or `LocalDate` codec out of the box |

The numbers measure each library with its defaults, not tuned: jsoniter-scala, for one, has options that change its
speed. Time only compares cleanly between runs on the same machine and JVM.

## Results

[`results/2026-12-04-4a38cc6-jvm.json`](results/2026-12-04-4a38cc6-jvm.json): commit `4a38cc6`, Apple M1 Pro (10 cores),
macOS 27.2, Temurin 21.0.13, SMH 1.0.1, 2 forks, 5×1 s warmup, 5×1 s measurement. Errors over 10% of the score are
shown (99.9% confidence).

**Read** (µs/op, lower is better)

| | Tupson | jsoniter-scala | zio-json | upickle | circe | play-json |
|---|---|---|---|---|---|---|
| user | 0.115 | 0.0522 | 0.0911 ±0.055 | 0.184 ±0.058 | 0.377 | 0.47 |
| team | 0.76 | 0.493 | 1.14 | 1.64 | 2.57 | 4.76 |
| 1,000 users | 58.8 | 33.7 | 99 | 134 | 213 | 395 |
| pet | 0.2 | 0.0585 ±0.015 | 0.116 | 0.23 | 0.349 | 0.576 |
| event | 0.177 | 0.0672 | 0.186 | — | 0.894 | 1.78 |

**Write** (µs/op, lower is better)

| | Tupson | jsoniter-scala | zio-json | upickle | circe | play-json |
|---|---|---|---|---|---|---|
| user | 0.134 | 0.0317 | 0.0543 | 0.113 | 0.191 | 0.579 |
| team | 0.445 | 0.251 | 0.493 | 2.42 | 1.95 | 3.78 |
| 1,000 users | 33.9 | 17.7 | 43.6 | 70.1 | 183 | 350 |
| pet | 0.141 | 0.0354 | 0.0589 | 0.147 | 0.276 | 0.621 |
| event | 0.127 | 0.0403 | 0.101 | — | 0.442 | 0.806 |
