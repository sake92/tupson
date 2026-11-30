---
layout: reference.html
title: Maps
description: Working with Maps in Tupson
---

# {{ page.title }}

`Map[String, T]` is written as a JSON object.
        
```scala
Map(
  "a" -> 5,
  "b" -> 123
).toJson()
// {"a":5,"b":123}
```

```scala
""" {"a":5,"b":123} """.parseJson[Map[String, Int]]
// Map(a -> 5, b -> 123)
```

Duplicate keys are rejected, and a missing `Map` field in a case class parses as an empty map.

Maps are limited in the sense that the values have to be of the same type.  
If you need them different, consider using [case classes](/reference/case-classes.html) or [dynamic JSON values](/reference/dynamic-json.html).
