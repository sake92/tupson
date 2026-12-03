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
If none fits, the error says why each one failed, e.g. `should be Int or String but it is Boolean`.  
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
Union members need distinct runtime classes for writing, so prefer
[literal types](/reference/literal-types.html) like `"on" | "off"` over generic types like `List[Int] | List[String]`.
