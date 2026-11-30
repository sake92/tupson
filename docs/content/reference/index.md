---
title: Reference
description: Tupson Reference
pagination:
  enabled: false
---

# {{ page.title }}

{%

set references = [
    { label: "Built-in Types", url: "/reference/index.html#built-in-types" },
    { label: "Option", url: "/reference/option.html" },
    { label: "Literal Types", url: "/reference/literal-types.html" },
    { label: "Collections", url: "/reference/collections.html" },
    { label: "Maps", url: "/reference/maps.html" },
    { label: "Simple Enums", url: "/reference/simple-enums.html" },
    { label: "Case Classes", url: "/reference/case-classes.html" },
    { label: "Flatten and Other", url: "/reference/object-annotations.html" },
    { label: "Sum Types", url: "/reference/sum-types.html" },
    { label: "Union Types", url: "/reference/union-types.html" },
    { label: "Named Tuples", url: "/reference/named-tuples.html" },
    { label: "Dynamic Json", url: "/reference/dynamic-json.html" }
]

%}

{% for reference in references %}- [{{ reference.label }}]({{ reference.url}})
{% endfor %}

## API at a glance

All of it comes from one import:

```scala
import ba.sake.tupson.{*, given}
```

| Call | What it does |
| ---- | ------------ |
| `value.toJson(spaces = 0, sort = false)` | write to a `String`; compact and in declaration order by default |
| `value.writeJson(out, spaces, sort)` | write UTF-8 to an `OutputStream` (flushed, not closed) |
| `values.writeJsonArray(out)` / `values.writeJsonLines(out)` | [stream](/tutorials/streaming.html) a JSON array / NDJSON |
| `string.parseJson[T]` | parse a `String`; also works on `Array[Byte]` and `InputStream` |
| `in.parseJsonArray[T]` / `in.parseJsonLines[T]` | lazily [stream](/tutorials/streaming.html) values from an `InputStream` |
| `JsonRW[A].bimap(...)(...)` / `.emap(...)(...)` | build a [custom codec](/howtos/plain-classes.html) from an existing one |

## Built-in types

These work out of the box, on JVM, Scala.js and Scala Native unless noted:

- `String`, `Char`, `Boolean`, `Int`, `Long`, `Float`, `Double`
- `java.math.BigDecimal`, `java.math.BigInteger` (exact, written as JSON numbers)
- `java.util.UUID`, `java.net.URI`, `java.net.URL`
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
- malformed JSON throws a plain `TupsonException("JSON parsing exception")`, with the underlying cause attached
- JSON that doesn't fit the type throws a `ParsingException` (a subclass), with `errors: Seq[ParseError]`.
  Each `ParseError(path, msg, value)` has a [JSONPath](https://www.ietf.org/archive/id/draft-goessner-dispatch-jsonpath-00.html) like `$.items[2].name`.
  At most 10 errors are collected per document.
