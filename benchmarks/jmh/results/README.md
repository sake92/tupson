# JMH results

Each file is JMH output after `scala-cli scripts/bench.scala -- strip`, which removes
local paths and keeps scores, errors, allocation per call and the JDK version.
Compare two files with:

```sh
scala-cli scripts/bench.scala -- diff OLD.json NEW.json
```

Time only compares cleanly between runs on the same machine, JDK and JMH settings.
Allocation per call (`gc.alloc.rate.norm`, B/op) does not depend on the machine.

Record each file here with its commit, machine (CPU, OS), JDK and JMH settings.

| File | Commit | Machine | JDK | JMH settings |
|---|---|---|---|---|
| [2026-11-27-18ec525-jdk21.json](2026-11-27-18ec525-jdk21.json) | `18ec525` | Intel i7-1165G7, 8 threads, Linux | Temurin 21.0.10 | `-prof gc`, 2 forks, 5×1 s warmup, 5×1 s measurement |

## Earlier, unrecorded runs

In the pre-cutover JDK 21 comparison, the new backend took a median of about
one-third the time and allocated 82% fewer bytes per operation across 22 paired
workloads. That was a one-fork run with short iterations. Dynamic JSON decoding
was slower and allocated more, and escaped-string decoding also allocated more.
These results describe those workloads and settings.
