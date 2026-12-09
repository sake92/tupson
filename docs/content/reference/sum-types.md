---
layout: reference.html
title: Sum Types
description: Working with Sum Types in Tupson
---

# {{ page.title }}

Here we mean `sealed trait`s, `sealed class`es and
  [non-singleton](https://docs.scala-lang.org/scala3/reference/enums/desugarEnums.html) `enum`s.  
Since they have one or more subtypes, we need to disambiguate between them somehow.  

The default discriminator Tupson uses is the `@type` key.  
Its value is the *simple type name* of class or enum case.  
This makes JSON independent of scala/java package and it is more readable.

```scala
enum Color derives JsonRW:
  case Hex(num: String)
  case Yellow

(Color.Hex("FFF"): Color).toJson()
// {"@type":"Hex","num":"FFF"}

(Color.Yellow: Color).toJson()
// {"@type":"Yellow"}
```

Case objects and parameterless enum cases are written as an object with only the discriminator.  
The discriminator may appear anywhere in the object when parsing, not only first.
When reading from an `InputStream`, Tupson buffers the object until it finds the discriminator, up to 32 MiB;
a discriminator later than that is an error. Tupson always writes it first, also with `sort = true`, which sorts
the keys after it.  
Only the sealed parent needs `derives JsonRW`. The subtypes don't get a codec of their own,
so type a value as the parent before writing it, e.g. `(Circle(1.5): Shape).toJson()`.

An unknown discriminator value is reported like any other parse error:

```scala
"""{"@type":"Triangle"}""".parseJson[Shape]
// ParsingException: $.@type: expected one of "Circle", "Rectangle", "Point", got "Triangle"
```

## Nested sealed types

A sealed type nested inside another is flattened: its cases are tagged by their own names, as if declared directly in the outer type, and use the outer discriminator.

```scala
sealed trait Shape derives JsonRW
sealed trait Polygon extends Shape
case class Square(side: Int) extends Polygon
case class Circle(r: Int) extends Shape

(Square(2): Shape).toJson()
// {"@type":"Square","side":2}
```

A case that extends two nested sealed types is one case.
Two different cases with the same name anywhere in the hierarchy, or a nested type with a different `@discriminator`,
are a compile error.

## Custom discriminator key

You can use some other key by annotating the sum type with `@discriminator`:

```scala
@discriminator("kind")
enum Notification derives JsonRW:
  case Email(to: String)
  case Sms(phone: String)

(Notification.Sms("+387 61 000 000"): Notification).toJson()
// {"kind":"Sms","phone":"+387 61 000 000"}
```

A subtype field with the same name as the discriminator is a compile error.

## Renaming cases

By default a case is tagged by its Scala name, so renaming the class changes the JSON.
Annotate the case with `@named` to choose its JSON name. `aliases` are names that are also accepted when parsing,
e.g. the names the case had before:

```scala
sealed trait Shape derives JsonRW
@named("circle", aliases = Seq("Circle", "round"))
case class Circle(r: Double) extends Shape

(Circle(1.5): Shape).toJson()
// {"@type":"circle","r":1.5}

"""{"@type":"Circle","r":1.5}""".parseJson[Shape]
// Circle(1.5)
```

- Only the name is written. Aliases are only accepted when parsing, and parse errors list only the names.
- After a rename the Scala name is no longer accepted unless you list it as an alias.
- Names and aliases must be string literals. A name used twice anywhere in the hierarchy is a compile error.
- `@named` goes on the cases, not on a nested sealed type: its cases are flattened into the outer type.
- It works the same on enum cases, and on [simple enums](/reference/simple-enums.html).

## Generic sum types

Parameterized sum types derive too:

```scala
sealed trait Expr[T] derives JsonRW
case class Const[T](value: T) extends Expr[T]
case class Add[T](left: Expr[T], right: Expr[T]) extends Expr[T]
```

True GADTs, where a case refines the type parameter (e.g. `case class IntLit(i: Int) extends Expr[Int]`), need a [custom codec](/howtos/plain-classes.html).

## Full example

<!-- example:start examples/src/main/scala/sumTypes.scala -->
```scala
import ba.sake.tupson.{*, given}

// Simple enum: written as a JSON string.
enum Semaphore derives JsonRW {
  case Red, Yellow, Green
}

// Sealed trait: written as an object with a "@type" discriminator.
sealed trait Shape derives JsonRW
case class Circle(radius: Double) extends Shape
case class Rectangle(width: Double, height: Double) extends Shape
case object Point extends Shape

// Custom discriminator key.
@discriminator("kind")
enum Notification derives JsonRW {
  case Email(to: String)
  case Sms(phone: String)
}

@main def sumTypes: Unit = {
  println(Semaphore.Red.toJson()) // "Red"
  println("\"Green\"".parseJson[Semaphore]) // Green

  val shapes: List[Shape] = List(Circle(1.5), Rectangle(2, 3), Point)
  println(shapes.toJson())
  // [{"@type":"Circle","radius":1.5},{"@type":"Rectangle","width":2.0,"height":3.0},{"@type":"Point"}]
  println(shapes.toJson().parseJson[List[Shape]] == shapes) // true

  val notification: Notification = Notification.Sms("+387 61 000 000")
  println(notification.toJson()) // {"kind":"Sms","phone":"+387 61 000 000"}

  try """{"@type":"Triangle"}""".parseJson[Shape]
  catch { case e: ParsingException => println(e.getMessage) }
  // $.@type: expected one of "Circle", "Rectangle", "Point", got "Triangle"
}
```
<!-- example:end -->
