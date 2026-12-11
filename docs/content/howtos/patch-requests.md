---
layout: howto.html
title: Handling PATCH requests
description: Model partial updates in Tupson
---

# {{ page.title }}

For an existing user with a required name and nullable address, a frontend expects these PATCH request bodies to mean:

```json
{}                    // keep every field unchanged
{ "address": null }  // clear the address
{ "name": "Ada" }   // replace the name
```

When a frontend sends a PATCH request without a field, it expects the existing value to remain unchanged. Model whether a field was sent separately from whether its value is nullable.

That distinction is awkward in many Scala JSON libraries. A field codec is often only asked to produce a JSON value, so it cannot say “omit my enclosing key” when the field should be left unchanged; doing so requires a custom product encoder.

Tupson has a built-in two-state `Patch[T]` type for this:

```scala
enum Patch[+A]:
  case Keep
  case Set(value: A)
```

- A missing key parses as `Patch.Keep`, and a present value as `Patch.Set(value)`.
- When writing an object, `Keep` fields are omitted entirely.
- Use `Patch[String]` for required fields, and `Patch[Option[String]]` for nullable fields, so JSON `null` becomes `Set(None)`.

<!-- example:start examples/src/main/scala/patch.scala -->
```scala
import ba.sake.tupson.{*, given}

case class UserPatch(name: Patch[String], address: Patch[Option[String]]) derives JsonRW

@main def patchExample: Unit =
  val userPatch = """{ "name": "Ada", "address": null }""".parseJson[UserPatch]
  println(userPatch) // UserPatch(Set(Ada), Set(None))

  val nameOnly = UserPatch(Patch.Set("Ada"), Patch.Keep)
  println(nameOnly.toJson()) // {"name":"Ada"}

  val noChanges = UserPatch(Patch.Keep, Patch.Keep)
  println(noChanges.toJson()) // {}
```
<!-- example:end -->

Applying the patch is then plain Scala:

```scala
case class User(name: String, address: Option[String])

def applyPatch(user: User, patch: UserPatch): User =
  user.copy(
    name = patch.name.getOrElse(user.name),
    address = patch.address.getOrElse(user.address)
  )
```

`Patch` also has `toOption` (`Some` for `Set`, `None` for `Keep`) and `map`, and `Patch(value)` is shorthand for `Patch.Set(value)`.

Use `Patch` only as an object field. A top-level `Patch.Keep` has no JSON representation and fails to write.
