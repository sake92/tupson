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
