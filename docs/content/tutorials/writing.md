---
layout: tutorial.html
title: Writing
description: Tupson Writing
---

# {{ page.title }}

Writing is really simple.  
Just call `.toJson()` on your data:

```scala
import ba.sake.tupson.{*, given}

case class WriteData(
  bln: Boolean,
  int: Int,
  dbl: Double,
  str: String,
  list: Seq[String]
) derives JsonRW

val data = WriteData(true, 5, 3.14, "xyz", Seq("a", "b"))

data.toJson()
// {"bln":true,"int":5,"dbl":3.14,"str":"xyz","list":["a","b"]}
```

By default the output is compact, with keys in declaration order.  
Pass `spaces` to pretty-print, and `sort = true` to sort object keys alphabetically:

```scala
data.toJson(spaces = 2)
// {
//   "bln": true,
//   "int": 5,
//   "dbl": 3.14,
//   "str": "xyz",
//   "list": [
//     "a",
//     "b"
//   ]
// }

data.toJson(sort = true)
// {"bln":true,"dbl":3.14,"int":5,"list":["a","b"],"str":"xyz"}
```

Sorted output is stable no matter how fields are declared, which is handy for snapshot tests and hashing.

To pass the same settings around, put them in a `WriteOptions`. Every writing method takes one:

```scala
val pretty = WriteOptions.default.withSpaces(2).withSort(true)
data.toJson(pretty)
data.writeJson(outputStream, pretty)
```

## Writing to an OutputStream

To skip building a `String`, write UTF-8 bytes directly to a `java.io.OutputStream`:

```scala
data.writeJson(outputStream)
data.writeJson(outputStream, spaces = 2, sort = true)
```

The stream is flushed but stays open.  
To write many values one at a time, see [streaming](/tutorials/streaming.html).
