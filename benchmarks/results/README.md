# Benchmark results

Each file is benchmark output (`-rf json`) after `scala-cli scripts/bench.scala -- strip`, which removes
local paths and keeps scores, errors and the runtime version.
Compare two files with:

```sh
scala-cli scripts/bench.scala -- diff OLD.json NEW.json
```

Time only compares cleanly between runs on the same machine, platform runtime and settings.

Record each file here with its commit, machine (CPU, OS), platform runtime, harness and settings.
Files before the switch to SMH came from upstream JMH and also hold allocation per call (`gc.alloc.rate.norm`).

| File | Commit | Machine | JDK | Settings |
|---|---|---|---|---|
| [2026-11-27-18ec525-jdk21.json](2026-11-27-18ec525-jdk21.json) | `18ec525` | Intel i7-1165G7, 8 threads, Linux | Temurin 21.0.10 | upstream JMH, `-prof gc`, 2 forks, 5×1 s warmup, 5×1 s measurement |

## Earlier, unrecorded runs

In the pre-cutover JDK 21 comparison, the new backend took a median of about
one-third the time and allocated 82% fewer bytes per operation across 22 paired
workloads. That was a one-fork run with short iterations. Dynamic JSON decoding
was slower and allocated more, and escaped-string decoding also allocated more.
These results describe those workloads and settings.
