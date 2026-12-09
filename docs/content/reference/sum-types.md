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

A case is always written with its Scala name, so renaming the class changes the JSON.
To keep reading JSON written before the rename, list the old names in `@aliases`:

```scala
sealed trait Shape derives JsonRW
@aliases("Round", "circle")
case class Circle(r: Double) extends Shape

(Circle(1.5): Shape).toJson()
// {"@type":"Circle","r":1.5}

"""{"@type":"Round","r":1.5}""".parseJson[Shape]
// Circle(1.5)
```

- Aliases are only accepted when parsing. Parse errors list only the Scala names.
- If the JSON name is not a valid identifier, use backticks: ``case class `my-case`(x: Int)`` is written as `"my-case"`.
- Aliases must be string literals. A name used twice anywhere in the hierarchy is a compile error.
- `@aliases` goes on the cases, not on a nested sealed type: its cases are flattened into the outer type.
- It works the same on enum cases, on [simple enums](/reference/simple-enums.html) and on [fields](/reference/object-annotations.html#aliases).

## Unknown cases

A newer producer may send cases your code doesn't know yet. Parsing them is an error, unless one case is marked `@fallback`:
values with an unknown discriminator are then parsed as that case.

```scala
sealed trait Hook derives JsonRW
case class Pushed(ref: String) extends Hook
@fallback case class UnknownHook(`@type`: String, @other rest: Map[String, Json]) extends Hook

"""{"@type":"Tagged","tag":"v1"}""".parseJson[Hook]
// UnknownHook("Tagged", Map("tag" -> Json.Str("v1")))

(UnknownHook("Tagged", Map("tag" -> Json.Str("v1"))): Hook).toJson()
// {"@type":"Tagged","tag":"v1"}
```

- A `String` field named like the discriminator keeps the tag that was read, and is written as the discriminator.
  Without one, the fallback case writes its own name.
- With an [`@other`](/reference/object-annotations.html#other) field it keeps the rest of the object, so unknown values round-trip unchanged.
- A missing or non-string discriminator is still an error.
- Only one case may be the fallback, nested sealed types included. It goes on a case, not on a nested sealed type.
- It works the same on [simple enums](/reference/simple-enums.html).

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
