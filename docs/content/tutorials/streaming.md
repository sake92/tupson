---
layout: tutorial.html
title: Streaming
description: Reading and writing large JSON arrays and NDJSON with Tupson
---

# {{ page.title }}

`toJson()` and `parseJson[T]` work on whole documents in memory.  
For big exports, log files or HTTP bodies with thousands of records, Tupson can stream values one at a time
over `java.io.InputStream` / `OutputStream`.  
Memory use is bounded by the largest *single value*, not the whole input.

Two layouts are supported:
- a top-level JSON **array**: `[{...},{...},...]`
- **NDJSON** (newline-delimited JSON, also known as JSON Lines): one value per line

## Writing

Call `writeJsonArray` or `writeJsonLines` on any `Iterator` / `Iterable`.
Values are encoded one by one, so an `Iterator` coming from a database cursor is never fully materialized.

```scala
import java.nio.file.{Files, Path}
import ba.sake.tupson.{*, given}

case class LogEntry(level: String, message: String) derives JsonRW

val entries: Iterator[LogEntry] = ???

val out = Files.newOutputStream(Path.of("logs.ndjson"))
try entries.writeJsonLines(out)
finally out.close()
```

Both methods flush the stream at the end but **do not close it**, so you can keep writing to it (e.g. an HTTP response).  
`writeJsonArray` accepts the same `spaces` and `sort` options as `toJson()`. `writeJsonLines` always writes compact values.

## Reading

Call `parseJsonArray[T]` or `parseJsonLines[T]` on an `InputStream`.  
You get back a `JsonStream[T]`, which is an `Iterator[T]` and an `AutoCloseable`:

```scala
val in = Files.newInputStream(Path.of("logs.ndjson"))
val stream = in.parseJsonLines[LogEntry]
try stream.filter(_.level == "ERROR").foreach(println)
finally stream.close() // also closes the InputStream
```

Nothing is read until you ask for the first value.  
For NDJSON, blank lines are ignored, and any whitespace may separate the values.

## Handling invalid values

By default `next()` throws a `ParsingException` for the first value that doesn't match `T`.  
Error paths include the value's position in the stream, e.g. `$[1].level`.

If you'd rather skip bad records and keep going, iterate over `results` instead.  
It yields an `Either[ParsingException, T]` for every value:

```scala
stream.results.foreach {
  case Right(entry) => println(s"ok: $entry")
  case Left(error)  => println(s"skipped: ${error.getMessage}")
}
```

Malformed JSON (a syntax error, not just a wrong type) always ends the stream with a `TupsonException`,
because there's no reliable way to find where the next value starts.

## Single documents

For a single JSON document you can skip the `String` too:

```scala
val config = Files.newInputStream(Path.of("config.json")).parseJson[MyConfig] // stream stays open
myConfig.writeJson(outputStream, spaces = 2) // flushed, stays open
```

`Array[Byte]` works as well: `bytes.parseJson[MyConfig]`.

## Full example

<!-- example:start examples/src/main/scala/streaming.scala -->
```scala
import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import ba.sake.tupson.{*, given}

case class LogEntry(level: String, message: String) derives JsonRW

@main def streaming: Unit = {
  // Any Iterator/Iterable is written one value at a time, without building the whole JSON string.
  val entries = Iterator.tabulate(3)(i => LogEntry("INFO", s"event $i"))

  val ndjson = new ByteArrayOutputStream()
  entries.writeJsonLines(ndjson)
  println(ndjson.toString("UTF-8"))
  // {"level":"INFO","message":"event 0"}
  // {"level":"INFO","message":"event 1"}
  // {"level":"INFO","message":"event 2"}

  // Read NDJSON lazily: memory use is bounded by the largest single value.
  val lines = new ByteArrayInputStream(ndjson.toByteArray).parseJsonLines[LogEntry]
  try lines.foreach(println)
  finally lines.close()

  // The same works for one big top-level JSON array.
  val array = new ByteArrayOutputStream()
  List(LogEntry("WARN", "disk"), LogEntry("ERROR", "boom")).writeJsonArray(array)
  println(array.toString("UTF-8"))
  // [{"level":"WARN","message":"disk"},{"level":"ERROR","message":"boom"}]

  val parsed = new ByteArrayInputStream(array.toByteArray).parseJsonArray[LogEntry]
  println(parsed.map(_.level).toList)
  // List(WARN, ERROR)

  // Use `results` to keep going past invalid values, instead of throwing on the first one.
  val messy = "{\"level\":\"INFO\",\"message\":\"ok\"}\n{\"level\":1}\n{\"level\":\"INFO\",\"message\":\"ok again\"}\n"
  new ByteArrayInputStream(messy.getBytes("UTF-8")).parseJsonLines[LogEntry].results.foreach {
    case Right(entry) => println(s"ok: $entry")
    case Left(error)  => println(s"skipped: ${error.getMessage}")
  }
  // ok: LogEntry(INFO,ok)
  // skipped: Key '$[1].level' with value '1' should be String but it is Number; Key '$[1].message' is missing
  // ok: LogEntry(INFO,ok again)
}
```
<!-- example:end -->
