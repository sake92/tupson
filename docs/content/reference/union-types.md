---
layout: reference.html
title: Union Types
description: Working with Union Types in Tupson
---

# {{ page.title }}

In Scala 3 you can use union types in the form `A | B | C`.

> Use case: Some APIs support "expanding objects".
E.g. they either return a `String` which is ID of that object, or full object `T` when you send a query string `expand=myObject`.
For this you can leverage union types in natural way: `someKey: String | MyObject`.

When parsing, Tupson will try all types (left to right) until it finds one that parses correctly.
Types that can't read the next JSON value (say, an object where `Int | String` expects a number or a string) are skipped
without trying them.
If none fits, the error says why each one failed, e.g. `expected Int or String, got true`.  
When writing, Tupson will use its runtime type to determine how to write the value.


```scala
"1".parseJson[Int | String | Boolean]
// 1: Int

""" "bla" """.parseJson[Int | String | Boolean]
// "bla": String

val value: Int | String = "abc"
value.toJson()
// "abc"
```

Order matters when alternatives overlap: put the more specific type first.  
A missing key reads as the default of the leftmost alternative that has one, so `None` for `Option[Int] | String`,
and [`dropNone`](/reference/option.html) leaves such a `None` out:

```scala
case class Query(id: String | Option[Int]) derives JsonRW

"{}".parseJson[Query]
// Query(None)
```

Writing only sees a value's runtime class, so alternatives must be told apart by it.
Tupson rejects a union at compile time when they can't be, as in `List[Int] | List[String]`,
`Option[Int] | Some[String]`, or named tuples with the same number of fields like `(x: Int) | (y: String)`:

```scala
summon[JsonRW[List[Int] | List[String]]]
// error: Cannot write union List[Int] | List[String]: List[Int] and List[String] can't be told apart at runtime. ...
```

Use distinct case classes, a sealed trait or enum, or [literal types](/reference/literal-types.html) like `"on" | "off"` instead.
Generic alternatives are fine when their classes differ, like `Option[Int] | List[String]`.
