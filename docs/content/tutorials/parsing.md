---
layout: tutorial.html
title: Parsing
description: Tupson Parsing
---

# {{ page.title }}

Let's start with a simple `case class MyData`.  
The class needs to derive the `JsonRW` typeclass.
```scala
import ba.sake.tupson.{*, given}

case class MyData(
    bln: Boolean,
    int: Int,
    s: String
) derives JsonRW
```

Then, you can call `parseJson[T]` function on a `String` to parse it to the desired type:
```scala
val res = """{ "bln":true, "int":5, "s":"dsds" }""".parseJson[MyData]
// MyData(true,5,dsds)
```

`parseJson[T]` also works on an `Array[Byte]` and a `java.io.InputStream` (read as UTF-8; the stream is left open).  
For large arrays or NDJSON, see [streaming](/tutorials/streaming.html).

## Malformed JSON

If the input is not valid JSON, you will get a `TupsonException` that says what was expected, at which byte, and
shows the input around it:
```scala
"""{"bln":true,}""".parseJson[MyData]
// TupsonException: Invalid JSON at byte 12: expected '"'
//   {"bln":true,}
//               ^
```

Input read from an `InputStream` reports the byte without the excerpt.
A UTF-8 byte order mark at the start of the input is skipped.

## Specific errors

If the JSON is valid but doesn't match the type, Tupson reports as many specific errors as it can,
instead of stopping at the first one:
```scala
"""{ "bln":123 }""".parseJson[MyData]
// ParsingException: $.bln: expected Boolean, got 123; $.int: missing; $.s: missing
```

At most 10 errors are collected per document, so a huge bad input doesn't produce a huge exception.  
A key that appears twice in the same object is always rejected.

## Collecting errors

You can catch `ParsingException` to collect the errors.  
This exception contains `errors: Seq[ParseError]`, the errors that happened while parsing.  
Every `ParseError(path, msg, value)` has a [JSONPath](https://www.ietf.org/archive/id/draft-goessner-dispatch-jsonpath-00.html#name-jsonpath-examples) path to the field which has errors in it,
the problem, and the JSON value found there, if any.

```scala
try {
  """{ "bln":123 }""".parseJson[MyData]
} catch {
  case pe: ParsingException =>
    println(pe.errors.mkString("\n"))
}
// ParseError($.bln,expected Boolean, got 123,Some(123))
// ParseError($.int,missing,None)
// ParseError($.s,missing,None)
```

That makes it easy to map errors to form fields, or return them in an API response.

Missing keys don't always fail: see [case classes](/reference/case-classes.html#missing-keys) for how defaults are filled in.
