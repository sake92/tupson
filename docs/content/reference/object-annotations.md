---
layout: reference.html
title: Flatten and Other
description: Inlining nested fields with @flatten and keeping unknown keys with @other
---

# {{ page.title }}

Two annotations on case class parameters change how an object maps to JSON.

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
