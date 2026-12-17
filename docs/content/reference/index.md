---
title: Reference
description: Tupson Reference
pagination:
  enabled: false
---

# {{ page.title }}

- [Built-in Types](#built-in-types)
{% for reference in site.data.project.references %}- [{{ reference.label }}]({{ reference.url}})
{% endfor %}

## API at a glance

All of it comes from one import:

```scala
import ba.sake.tupson.{*, given}
```

| Call | What it does |
| ---- | ------------ |
| `value.toJson(spaces = 0, sort = false, dropNone = false)` | write to a `String`; compact and in declaration order by default; `sort = true` sorts keys, after a sum type's discriminator; `dropNone = true` [leaves out `None` fields](/reference/option.html#option-fields) |
| `value.toJson(options)` | write as a `WriteOptions` says, e.g. `WriteOptions.default.withSpaces(2).withSort(true).withDropNone(true)`; `writeJson`, `writeJsonArray` and `writeJsonLines` take one too |
| `value.writeJson(out, spaces, sort)` | write UTF-8 to an `OutputStream` (flushed, not closed) |
| `values.writeJsonArray(out)` / `values.writeJsonLines(out)` | [stream](/tutorials/streaming.html) a JSON array / NDJSON |
| `string.parseJson[T]` | parse a `String`; also works on `Array[Byte]` and `InputStream` |
| `in.parseJsonArray[T]` / `in.parseJsonLines[T]` | lazily [stream](/tutorials/streaming.html) values from an `InputStream` |
| `JsonRW[A].bimap(...)(...)` / `.emap(...)(...)` | build a [custom codec](/howtos/plain-classes.html) from an existing one |
| `codec.withName("Email")` / `.withExample("amira@example.com")` | name the type, and show an example, in [wrong-type errors](/howtos/plain-classes.html) |

## Built-in types

These work out of the box, on JVM, Scala.js and Scala Native unless noted:

- `String`, `Char` (a one-character string), `Boolean`, `Byte`, `Short`, `Int`, `Long`, `Float`, `Double`
- `BigDecimal`, `BigInt`, `java.math.BigDecimal`, `java.math.BigInteger` (exact, written as JSON numbers)
- `java.util.UUID`, `java.net.URI`
- `java.net.URL` (JVM and Scala Native only)
- `java.util.Currency`, `java.util.Locale` (JVM only)
- `java.time`: `Instant`, `Duration`, `Period`, `LocalDate`, `LocalTime`, `LocalDateTime`, `OffsetDateTime`, `OffsetTime`,
  `ZonedDateTime`, `ZoneId`, `ZoneOffset`, `YearMonth`, `MonthDay`, `Year`, `Month`, `DayOfWeek`,
  written as their ISO-8601 strings (on Scala.js/Native this needs [scala-java-time](https://github.com/cquiroz/scala-java-time))
- `Option`, `Seq`, `List`, `Set`, `Array`, `Map[String, T]`
- `Json`, `Patch[T]`, literal types, union types, named tuples

```scala
123.toJson() // 123
"""123""".parseJson[Int] // 123

java.time.LocalDate.of(2026, 12, 31).toJson() // "2026-12-31"
```

## Errors

Parsing throws a `TupsonException`:
- malformed JSON throws a plain `TupsonException` naming the byte where parsing failed and what was expected there,
  with the input around it and the underlying parser error attached as the cause
- JSON nested deeper than 512 levels throws a plain `TupsonException`, so hostile input can't overflow the stack
- JSON that doesn't fit the type throws a `ParsingException` (a subclass), with `errors: Seq[ParseError]`.
  Each `ParseError(path, msg, value)` has a [JSONPath](https://www.ietf.org/archive/id/draft-goessner-dispatch-jsonpath-00.html) like `$.items[2].name`.
  At most 10 errors are collected per document.
  A number a type can't hold is one of these errors: out of range for `Byte`, `Short`, `Int`, `Long`, `Float` or `Double`, a fraction or exponent for an integer type, or a `BigInt`/`BigDecimal` with more than 307 digits or a decimal exponent beyond ±6177.

Writing a value JSON can't represent (`NaN`, infinities, unpaired surrogates in strings), or one nested deeper than
512 levels, throws a `TupsonException`. Anything Tupson writes, it can read back.
