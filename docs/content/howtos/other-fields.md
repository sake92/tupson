---
layout: howto.html
title: Keeping unknown fields with @other
description: Round-trip JSON objects with fields you don't model, or detect unexpected keys
---

# {{ page.title }}

By default Tupson ignores keys that your case class doesn't declare.  
That's usually what you want, but it **loses data** when you read an object, change it, and write it back.  
For example, a settings file that a newer version of your app has added keys to,
or a document you proxy to another service.

Add a `Map[String, Json]` field annotated with `@other`. It collects every key that no other field claims,
and writes them back as normal sibling keys:

```scala
case class Settings(
    theme: String,
    @other rest: Map[String, Json]
) derives JsonRW

val settings = stored.parseJson[Settings]
settings.copy(theme = "dark").toJson() // all unknown keys are still there
```

The values are [dynamic JSON](/reference/dynamic-json.html), so you can inspect them too.
That also gives you a **strict mode**: check `rest` and reject keys you don't expect.

Things to know:
- With no unknown keys, the field is simply an empty map.
- The field must be exactly `Map[String, Json]`. Any other type, e.g. `Map[String, Int]` or `Json`, is a compile error.
- Only one `@other` field is allowed per class.
- The keys keep their original order.
- Writing fails with a `TupsonException` if the map contains a key that's also a declared field.

## Full example

<!-- example:start examples/src/main/scala/otherFields.scala -->
```scala
import ba.sake.tupson.{*, given}

// We only care about `theme`, but the settings file has many more keys,
// some written by newer versions of the app.
case class Settings(
    theme: String,
    @other rest: Map[String, Json]
) derives JsonRW

@main def otherFields: Unit = {
  val stored = """{"theme":"light","fontSize":14,"plugins":["git"],"beta":{"newEditor":true}}"""

  val settings = stored.parseJson[Settings]
  println(settings.rest.keys.mkString(", "))
  // fontSize, plugins, beta

  // Change what we know, write everything back: unknown keys survive the round trip.
  println(settings.copy(theme = "dark").toJson())
  // {"theme":"dark","fontSize":14,"plugins":["git"],"beta":{"newEditor":true}}

  // Or be strict, and reject keys you don't expect.
  val unexpected = settings.rest.keySet -- Set("fontSize", "plugins")
  if unexpected.nonEmpty then println(s"Unknown settings: ${unexpected.mkString(", ")}")
  // Unknown settings: beta
}
```
<!-- example:end -->

See also the [reference](/reference/object-annotations.html) for all the rules.
