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
