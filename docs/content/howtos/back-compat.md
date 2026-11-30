---
layout: howto.html
title: Maintaining backwards compatibility
description: Maintaining backwards compatibility in Tupson
---

# {{ page.title }}


Let's say you have a `case class MyConfig(url: String)`.  
Now you need to add another property: `port: Int`, but **without breaking existing serialized values**.

You have 2 options:
1. use an `Option[Int]`, and set a default value later if it is missing
2. use a `Int = MyDefaultValue` to avoid `Option` gymnastics

## Using Option

Using `Option[T]` is handy when you don't have a default value.  
A missing key parses as `None`, but it's a bit cumbersome to handle:
```scala
case class MyConfig(url: String, port: Option[Int]) derives JsonRW
parsedConfig.port.getOrElse(...)
```

## Using default value

If you do have a default value for a particular property, by all means do use it.  
It will make your life much easier, you can pretend it was always there:

```scala
case class MyConfig(url: String, port: Int = 1234) derives JsonRW
```

The same goes for collections and maps: a missing key parses as an empty one, no default needed.  
Unknown keys are ignored, so *removing* a field is backwards compatible too.

## Full example

<!-- example:start examples/src/main/scala/backwards.scala -->
```scala
import ba.sake.tupson.{*, given}

@main def backwards: Unit = {

  val oldConfig = ConfigV1("http://example.com")
  val oldConfigJson = oldConfig.toJson()
  println(oldConfigJson)

  val newConfig1 = oldConfigJson.parseJson[ConfigV2]
  println(newConfig1.toJson())

  val newConfig2 = oldConfigJson.parseJson[ConfigV3]
  println(newConfig2.toJson())
}

case class ConfigV1(url: String) derives JsonRW

case class ConfigV2(url: String, port: Option[Int]) derives JsonRW

case class ConfigV3(url: String, port: Int = 1234) derives JsonRW
```
<!-- example:end -->
