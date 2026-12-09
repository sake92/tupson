---
layout: reference.html
title: Case Classes
description: Working with Case Classes in Tupson
---

# {{ page.title }}

Case classes are (de)serialized as JSON objects, with keys in declaration order:

```scala
import ba.sake.tupson.{*, given}

case class Address(street: String) derives JsonRW
case class Person(name: String, age: Int, address: Address) derives JsonRW

Person("Meho", 33, Address("Sebilj")).toJson()
// {"name":"Meho","age":33,"address":{"street":"Sebilj"}}
```

Recursive, mutually recursive and generic case classes (`case class Box[T](value: T)`) derive too.  
Use backticks for [unusual key names](/howtos/weird-key-names.html).

## Missing keys

When a key is missing, Tupson uses, in order:
1. the constructor default argument, if any (evaluated each time it's needed)
2. an empty value for `Option`, `Seq`/`List`/`Set`/`Array`, `Map` and `Patch` (`None`, empty, `Patch.Keep`)
3. otherwise, a `missing` error

```scala
case class Job(name: String, retries: Int = 3, email: Option[String], tags: Seq[String]) derives JsonRW

"""{"name":"backup"}""".parseJson[Job]
// Job(backup,3,None,List())
```

See [backwards compatibility](/howtos/back-compat.html) for how to use this when evolving a model.

## Unknown and duplicate keys

Unknown keys are ignored. Keep them with an [`@other`](/reference/object-annotations.html) field.  
A key that appears twice is rejected with a `TupsonException`.

## Renamed fields

Keys are the field names. To keep reading a field's old key after renaming it, list it in [`@aliases`](/reference/object-annotations.html#aliases).

## Nesting without nesting

[`@flatten`](/reference/object-annotations.html) inlines the fields of a nested case class into the parent object.

## Plain classes

`derives JsonRW` needs a case class. For a normal `class`, see [codecs for plain classes](/howtos/plain-classes.html).
