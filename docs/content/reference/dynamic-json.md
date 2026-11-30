---
layout: reference.html
title: Dynamic JSON
description: Working with Dynamic JSON in Tupson
---

# {{ page.title }}

Sometimes you don't know the structure of an incoming JSON payload.  
Use Tupson's `Json` type for those parts. It's a small sealed trait with a case per JSON value kind:

| JSON           | `Json` case                          |
| -------------- | ------------------------------------ |
| `null`         | `Json.Null`                          |
| `true`/`false` | `Json.Bool(value: Boolean)`          |
| number         | `Json.Num(raw: String)`              |
| string         | `Json.Str(value: String)`            |
| array          | `Json.Arr(values: Vector[Json])`     |
| object         | `Json.Obj(fields: VectorMap[String, Json])` |

```scala
case class MyData(
  str: String,
  dynamic: Json // this key's data can be anything: null, string, object, array...
) derives JsonRW
```

A few things to know:
- Numbers are kept as their exact text, so big or precise numbers don't lose anything. Convert them yourself, e.g. `BigDecimal(num.raw)`.
- Objects keep their key order, and duplicate keys are rejected.
- The codec is a `JsonRW[Json]`, so type a hand-built value as `Json`, not as `Json.Obj`.
- Use an [`@other`](/reference/object-annotations.html) field to keep only the *unknown* keys of an object dynamic.

## Full example

<!-- example:start examples/src/main/scala/dynamic.scala -->
```scala
import scala.collection.immutable.VectorMap
import ba.sake.tupson.{*, given}

case class Event(kind: String, payload: Json) derives JsonRW

@main def dynamic: Unit = {
  val event = """{"kind":"click","payload":{"x":10,"y":20.5,"tags":["a"],"meta":null}}""".parseJson[Event]
  println(event.payload)
  // Obj(VectorMap(x -> Num(10), y -> Num(20.5), tags -> Arr(Vector(Str(a))), meta -> Null))

  event.payload match {
    case Json.Obj(fields) => println(fields.keys.mkString(", ")) // x, y, tags, meta
    case _                => println("not an object")
  }

  // Build JSON by hand. Numbers keep their exact textual form.
  // Type it as `Json`: there is a codec for `Json`, not for each case like `Json.Obj`.
  val built: Json = Json.Obj(VectorMap("id" -> Json.Num("12345678901234567890"), "ok" -> Json.Bool(true)))
  println(built.toJson()) // {"id":12345678901234567890,"ok":true}

  // Parse any JSON document without a schema.
  println("[1, \"two\", false]".parseJson[Json]) // Arr(Vector(Num(1), Str(two), Bool(false)))
}
```
<!-- example:end -->
