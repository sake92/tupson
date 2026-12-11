---
layout: reference.html
title: Named Tuples
description: Working with Named Tuples in Tupson
---

# {{ page.title }}

In Scala 3 you can use named tuples in the form `(a = "mystring", b = 123)`.  
They are (de)serialized as JSON objects, just like case classes, without needing a `derives` clause.

```scala
type Person = (name: String, age: Int)

val nt1: Person = (name = "Mujo", age = 35)
nt1.toJson()
// {"name":"Mujo","age":35}

""" { "name": "Mujo", "age": 35 } """.parseJson[Person]
// (Mujo,35)
```

A missing key falls back to the member type's default, the same way it does for a case class field with no default argument.
That means `None` for an `Option`, an empty collection for a `Seq`, `List`, `Set` or `Map`, and otherwise an error:

```scala
type Body = (name: String, folderId: Option[Long], tags: Option[Seq[String]])

"""{"name":"x"}""".parseJson[Body]
// (x,None,None)

"{}".parseJson[Body]
// ParsingException: $.name: missing
```

Named tuples are handy for one-off shapes, and as the JSON form of a [plain class](/howtos/plain-classes.html).

Singleton [literal](/reference/literal-types.html) members are supported too:

```scala
type Marker = (kind: "abc")

val marker: Marker = (kind = "abc")
marker.toJson()
// {"kind":"abc"}
```
