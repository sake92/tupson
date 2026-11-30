---
title: Tupson
description: Tupson - stupid simple Scala 3 library for writing and reading JSON
pagination:
  enabled: false
---

# {{ page.title }}

Tupson is a minimalistic Scala 3 library for writing and reading JSON.  
It runs on the JVM, Scala.js and Scala Native.

```scala
import ba.sake.tupson.{*, given}

case class Person(name: String, age: Int) derives JsonRW

Person("Meho", 33).toJson()
// {"name":"Meho","age":33}

"""{"name":"Meho","age":33}""".parseJson[Person]
// Person(Meho,33)
```

- `derives JsonRW` for case classes, enums and sealed traits. No implicit configuration.
- Path-aware errors that report every problem at once: `Key '$.address.street' is missing`.
- Fast, using [jsoniter-scala](https://github.com/plokhotnyuk/jsoniter-scala) under the hood.
- `String`, `Array[Byte]` and `InputStream` input, plus [streaming](/tutorials/streaming.html) of large arrays and NDJSON.
- Integrations for [Typesafe Config](/tutorials/parsing-config.html) and [sttp client4](/tutorials/sttp.html).
  
Jump right into:
- [Tutorials](/tutorials) to get you started
- [How-Tos](/howtos) to get answers for some common questions
- [Reference](/reference) to see detailed information
- [Philosophy](/philosophy) to get insights into design decisions
