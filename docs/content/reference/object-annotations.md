---
layout: reference.html
title: Field Annotations
description: Renamed fields with @aliases, inlining nested fields with @flatten and keeping unknown keys with @other
---

# {{ page.title }}

Three annotations on case class parameters change how an object maps to JSON.

## @aliases

A field is always written with its Scala name. `@aliases` lists other keys it is read from, e.g. its names before a rename:

```scala
case class User(@aliases("userName", "user_name") username: String) derives JsonRW

"""{"userName":"ada"}""".parseJson[User]
// User(ada)

User("ada").toJson()
// {"username":"ada"}
```

- An error in a value read from an alias points at that key, e.g. `$.userName`.
- The name and its aliases are one field: an object with both is a duplicate key error.
- A key used by two fields, or by a field and the discriminator, is a compile error.
- Not supported on `@flatten` and `@other` fields, which have no key of their own. Aliases work inside a flattened class.
- `@aliases` also works on [sum type cases](/reference/sum-types.html#renaming-cases).

## @flatten

`@flatten` writes the fields of a nested case class directly into the enclosing JSON object,
and reads them back from there:

```scala
case class Audit(createdBy: String, version: Int = 1) derives JsonRW
case class Document(id: String, @flatten audit: Audit) derives JsonRW

Document("doc-1", Audit("ada", 2)).toJson()
// {"id":"doc-1","createdBy":"ada","version":2}
```

- Error paths point at the real JSON keys, e.g. `$.createdBy`.
- Defaults of the flattened fields work as usual. A default on the `@flatten` parameter itself is used only if *none* of its fields are present.
- The flattened type must be a case class. Nesting `@flatten` works, but recursion doesn't.
- Duplicate keys (e.g. both classes having an `id`) are rejected at **compile time**, as is a field clashing with a sum type's discriminator.

## @other

`@other` on a `Map[String, Json]` parameter collects every key that no other field claims.  
When writing, those keys are written back as normal fields. This lets you round-trip JSON with fields you don't model:

```scala
case class Document(
    id: String,
    @other extra: Map[String, Json]
) derives JsonRW
```

- Only one `@other` field is allowed per class, and it can't sit inside a `@flatten`ed class.
- Writing fails with a `TupsonException` if `extra` contains a key that's also a declared field.
- Values are [dynamic JSON](/reference/dynamic-json.html) and keep their original key order.

## How-tos

- [Sharing fields with @flatten](/howtos/flatten.html)
- [Keeping unknown fields with @other](/howtos/other-fields.html)
