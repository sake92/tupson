---
title: Quickstart
description: Tupson Quickstart
---

# {{ page.title }}

## Scastie

Quickest way to start playing with Tupson is with this [Scastie example](https://scastie.scala-lang.org/KQfj7lUST0i2Iz4lZOEwOQ).

## Mill

```scala
def mvnDeps = super.mvnDeps() ++ Seq(
  mvn"ba.sake::tupson:{{site.data.project.artifact.version}}"
)
```

## Sbt

```scala
libraryDependencies ++= Seq(
  "ba.sake" %% "tupson" % "{{site.data.project.artifact.version}}"
)
```

For Scala.js and Scala Native use `%%%`.

## Scala CLI

```scala
//> using dep ba.sake::tupson:{{site.data.project.artifact.version}}
```

No extra compiler options are needed.

## First steps

Import everything from `ba.sake.tupson`, including the givens, and derive `JsonRW` for your types:

```scala
import ba.sake.tupson.{*, given}

case class Address(street: String) derives JsonRW
case class Person(name: String, age: Int, address: Address) derives JsonRW

val json = Person("Meho", 33, Address("Sebilj")).toJson()
// {"name":"Meho","age":33,"address":{"street":"Sebilj"}}

json.parseJson[Person]
// Person(Meho,33,Address(Sebilj))
```

Parameterized products and sums can derive `JsonRW` too:

```scala
case class Gen[T](value: T) derives JsonRW

sealed trait Expr[T] derives JsonRW
case class Const[T](value: T) extends Expr[T]
case class Add[T](left: Expr[T], right: Expr[T]) extends Expr[T]
```

This covers parameterized ADTs. True GADT case refinements still need a [custom codec](/howtos/plain-classes.html).

## Examples

From a checkout of the [Tupson repository](https://github.com/sake92/tupson), run the [examples](https://github.com/sake92/tupson/tree/main/examples/src/main/scala) with Deder:

```sh
deder exec -m examples -t runMain write
```

Available examples: `write`, `parse`, `roundtrip`, `backwards`, `patchExample`, `customCodecs`, `sumTypes`,
`objectAnnotations`, `dynamic`, `streaming` and `sttpExample`.
