---
layout: howto.html
title: Maintaining backwards compatibility
description: Maintaining backwards compatibility in Tupson
---

# {{ page.title }}

JSON outlives code: old documents sit in databases, old clients keep sending requests, newer producers send things you don't know yet.
Here is how to change your models without breaking any of them.

## Adding a field

Let's say you have a `case class MyConfig(url: String)`, and you need to add a `port: Int`.

Use an `Option[Int]` when there's no sensible default. A missing key parses as `None`:
```scala
case class MyConfig(url: String, port: Option[Int]) derives JsonRW
parsedConfig.port.getOrElse(...)
```

If you do have a default, use it. It will make your life much easier, you can pretend it was always there:
```scala
case class MyConfig(url: String, port: Int = 1234) derives JsonRW
```

The same goes for collections and maps: a missing key parses as an empty one, no default needed.

## Removing a field

Unknown keys are ignored, so removing a field is backwards compatible.
To keep them anyway, e.g. to write the object back unchanged, use an [`@other`](/reference/object-annotations.html#other) field.

## Renaming a field or a case

Tupson always writes the Scala name. List the old names in `@aliases`, and they are still accepted when parsing:

```scala
case class User(@aliases("userName") username: String) derives JsonRW

sealed trait Shape derives JsonRW
@aliases("Circle") case class Round(r: Double) extends Shape
```

The same works on enum cases. See [field aliases](/reference/object-annotations.html#aliases) and [renaming cases](/reference/sum-types.html#renaming-cases).

## Cases from a newer producer

A producer may add a case, e.g. a new event type, before your code knows it.
Mark one case `@fallback`, and unknown discriminators parse as that case instead of failing.
With a field named like the discriminator and an `@other` field, it writes the value back unchanged:

```scala
@fallback case class OtherShape(`@type`: String, @other rest: Map[String, Json]) extends Shape
```

See [unknown cases](/reference/sum-types.html#unknown-cases).

## A breaking change of shape

When the shape changes too much for defaults and aliases, keep the old model and parse a [union](/reference/union-types.html) of both.
Alternatives are tried left to right, so put the current one first, then migrate:

```scala
case class ServerV1(host: String, port: Int) derives JsonRW
case class ServerV2(url: String) derives JsonRW

def migrate(server: ServerV2 | ServerV1): ServerV2 = server match {
  case current: ServerV2    => current
  case ServerV1(host, port) => ServerV2(s"http://$host:$port")
}

migrate(json.parseJson[ServerV2 | ServerV1])
```

The migration is plain code: easy to find, and to test.

## Full example

<!-- example:start examples/src/main/scala/backwards.scala -->
```scala
import ba.sake.tupson.{*, given}

@main def backwards: Unit = {
  // Adding a field: Option, or a default.
  val oldConfigJson = ConfigV1("http://example.com").toJson()
  println(oldConfigJson.parseJson[ConfigV2]) // ConfigV2(http://example.com,None)
  println(oldConfigJson.parseJson[ConfigV3]) // ConfigV3(http://example.com,1234)

  // Renaming a field or a case: the old names in @aliases.
  println("""{"userName":"ada"}""".parseJson[Account]) // Account(ada)
  println("""{"@type":"Circle","r":1.5}""".parseJson[Figure]) // Round(1.5)

  // Cases from a newer producer: a @fallback case.
  val unknown = """{"@type":"Triangle","a":3}""".parseJson[Figure]
  println(unknown) // OtherFigure(Triangle,VectorMap(a -> Num(3)))
  println(unknown.toJson()) // {"@type":"Triangle","a":3}

  // A breaking change of shape: read either version, migrate the old one.
  val old = """{"host":"example.com","port":80}""".parseJson[ServerV2 | ServerV1]
  println(migrate(old)) // ServerV2(http://example.com:80)
  val current = """{"url":"http://example.com:8080"}""".parseJson[ServerV2 | ServerV1]
  println(migrate(current)) // ServerV2(http://example.com:8080)
}

case class ConfigV1(url: String) derives JsonRW

case class ConfigV2(url: String, port: Option[Int]) derives JsonRW

case class ConfigV3(url: String, port: Int = 1234) derives JsonRW

case class Account(@aliases("userName") username: String) derives JsonRW

sealed trait Figure derives JsonRW
@aliases("Circle") case class Round(r: Double) extends Figure
@fallback case class OtherFigure(`@type`: String, @other rest: Map[String, Json]) extends Figure

case class ServerV1(host: String, port: Int) derives JsonRW
case class ServerV2(url: String) derives JsonRW

// Parsing ServerV2 | ServerV1 tries ServerV2 first, then ServerV1.
def migrate(server: ServerV2 | ServerV1): ServerV2 = server match {
  case current: ServerV2    => current
  case ServerV1(host, port) => ServerV2(s"http://$host:$port")
}
```
<!-- example:end -->
