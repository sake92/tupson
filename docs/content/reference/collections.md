---
layout: reference.html
title: Collections
description: Working with Collections in Tupson
---

# {{ page.title }}

`Seq[T]`, `List[T]`, `Set[T]` and `Array[T]` are written as JSON arrays.

```scala
Seq.empty[String].toJson()
// []

Seq("a", "b").toJson()
// ["a","b"]
```

```scala
""" [] """.parseJson[Seq[String]]
// List()

""" ["a","b"] """.parseJson[Seq[String]]
// List(a, b)
```

Errors point at the failing element:

```scala
""" [1, "two", 3] """.parseJson[List[Int]]
// ParsingException: $[1]: expected Int, got "two"
```

## Missing vs null

As a case class field, a **missing** collection key parses as an empty collection.  
An explicit `null` is an error, since `null` is not an array. Use `Option[Seq[T]]` if you need to tell them apart.

```scala
case class Batch(items: List[Int]) derives JsonRW

"{}".parseJson[Batch]
// Batch(List())

"""{"items":null}""".parseJson[Batch]
// ParsingException: $.items: expected List, got null
```

For very large top-level arrays, see [streaming](/tutorials/streaming.html).
