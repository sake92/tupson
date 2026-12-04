---
layout: howto.html
title: Codecs for plain classes
description: Writing a JsonRW for a non-case class, or a validated wrapper type
---

# {{ page.title }}

`derives JsonRW` works for case classes, enums and sealed traits.  
A "normal" class like `class Money(val amount: Long, val currency: String)` has no `Mirror`, so it can't derive a codec.

Instead, take a codec Tupson already has and **map** it:

- `bimap(read)(write)` converts in both directions. If `read` throws, for example a constructor's `require`, the
  exception's message becomes a normal path-aware `ParseError`.
- `emap(read)(write)` is the same, but `read` returns `Either[String, B]`, so you choose the message: a
  `Left(message)` becomes the `ParseError`.

Either way, the errors are collected together with other field errors, and show the value that failed.

Put the `given` in the companion object, so it's found without any import.

## A plain class as a JSON object

Pick a type with the JSON shape you want. A [named tuple](/reference/named-tuples.html) works well, because it needs no extra declarations:

```scala
class Money(val amount: Long, val currency: String)

object Money {
  given JsonRW[Money] =
    JsonRW[(amount: Long, currency: String)].bimap(t => Money(t.amount, t.currency))(m =>
      (amount = m.amount, currency = m.currency)
    )
}
```

A private case class works just as well:

```scala
object Money {
  private case class MoneyJson(amount: Long, currency: String) derives JsonRW

  given JsonRW[Money] =
    JsonRW[MoneyJson].bimap(j => Money(j.amount, j.currency))(m => MoneyJson(m.amount, m.currency))
}
```

## A wrapper as a JSON string

Map a scalar codec to write a wrapper type as a bare value, with validation:

```scala
case class Email(value: String)

object Email {
  given JsonRW[Email] = JsonRW[String]
    .emap(value => if value.contains('@') then Right(Email(value)) else Left("must contain @"))(_.value)
    .withName("Email")
    .withExample("amira@example.com")
}

"\"amira\"".parseJson[Email]
// ParsingException: Key '$' with value '"amira"' must contain @
"42".parseJson[Email]
// ParsingException: Key '$' with value '42' should be Email, like 'amira@example.com', but it is Number
```

`withName` and `withExample` are optional, and work on any codec. They describe the type in errors where the JSON has
the wrong type; without them, those errors name the type you mapped from (`should be String but it is Number`).

The same works for opaque types and Scala 2-style value classes.

## Full example

Custom codecs compose with derived ones: `Invoice` derives its codec, and uses `Money`, `Email` and the built-in `LocalDate` codec for its fields.

<!-- example:start examples/src/main/scala/customCodecs.scala -->
```scala
import java.time.LocalDate
import ba.sake.tupson.{*, given}

// A plain (non-case) class: `derives JsonRW` only works for case classes,
// so we map it to and from a shape Tupson already knows.
class Money(val amount: Long, val currency: String) {
  override def toString: String = s"Money($amount, $currency)"
}

object Money {
  // Reuse a derived codec of a named tuple with the same fields.
  given JsonRW[Money] =
    JsonRW[(amount: Long, currency: String)].bimap(t => Money(t.amount, t.currency))(m =>
      (amount = m.amount, currency = m.currency)
    )
}

// A wrapper that should be written as a plain JSON string, with validation.
case class Email(value: String)

object Email {
  given JsonRW[Email] = JsonRW[String].emap { value =>
    if value.contains('@') then Right(Email(value)) else Left("must contain @")
  }(_.value)
}

// Custom codecs compose with derived ones.
case class Invoice(to: Email, total: Money, due: LocalDate) derives JsonRW

@main def customCodecs: Unit = {
  val invoice = Invoice(Email("ada@example.org"), Money(4200, "EUR"), LocalDate.of(2026, 12, 31))
  val json = invoice.toJson()
  println(json)
  // {"to":"ada@example.org","total":{"amount":4200,"currency":"EUR"},"due":"2026-12-31"}

  println(json.parseJson[Invoice])
  // Invoice(Email(ada@example.org),Money(4200, EUR),2026-12-31)

  try """{"to":"ada","total":{"amount":1,"currency":"EUR"},"due":"2026-12-31"}""".parseJson[Invoice]
  catch { case e: ParsingException => println(e.errors) }
  // Vector(ParseError($.to,must contain @,None))
}
```
<!-- example:end -->
