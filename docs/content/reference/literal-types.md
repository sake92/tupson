---
layout: reference.html
title: Literal Types
description: Working with Literal Types in Tupson
---

# {{ page.title }}

Literal (singleton) types of `String`, `Char`, `Boolean`, `Int`, `Long`, `Float` and `Double` are supported.  
Parsing only accepts that exact value.

```scala
case class Marker(kind: "abc") derives JsonRW

Marker("abc").toJson()
// {"kind":"abc"}

"""{"kind":"abc"}""".parseJson[Marker]
// Marker(abc)

"""{"kind":"xyz"}""".parseJson[Marker]
// ParsingException
```

They work in case classes, [named tuples](/reference/named-tuples.html) and [union types](/reference/union-types.html),
e.g. `"on" | "off"` or `200 | 404`.
