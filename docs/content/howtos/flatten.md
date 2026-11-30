---
layout: howto.html
title: Sharing fields with @flatten
description: Reuse a group of fields across JSON objects without nesting them
---

# {{ page.title }}

Many APIs repeat the same group of fields at the **top level** of different objects:
pagination info, audit timestamps, tracing ids...

```json
{ "titles": ["Dune"], "page": 1, "total": 41 }
```

Copying `page` and `total` into every case class is tedious and easy to get out of sync.  
A plain nested field (`paging: Paging`) would expect `{"paging": {...}}` instead, which is not the JSON you have.

Annotate the field with `@flatten`. The fields of the nested case class are then read from, and written to, the enclosing object:

<!-- example:start examples/src/main/scala/flatten.scala -->
```scala
import ba.sake.tupson.{*, given}

case class Paging(page: Int, total: Long) derives JsonRW
case class BookPage(titles: List[String], @flatten paging: Paging) derives JsonRW

@main def flatten: Unit = {
  val json = BookPage(List("Dune"), Paging(1, 41)).toJson()
  println(json) // {"titles":["Dune"],"page":1,"total":41}
  println(json.parseJson[BookPage]) // BookPage(List(Dune),Paging(1,41))
}
```
<!-- example:end -->

In Scala you still work with a proper `Paging` value (`bookPage.paging.total`), and can pass it around or reuse logic for it.

Things to know:
- Defaults inside the flattened class work as usual.
- Error paths use the real JSON keys, e.g. `$.page`, not `$.paging.page`.
- A key clash between the parent and the flattened class (or a sum type's discriminator) is a **compile error**.
- The flattened type must be a case class, and can itself contain `@flatten` fields.


See also the [reference](/reference/object-annotations.html) for all the rules.
