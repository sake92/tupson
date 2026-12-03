package ba.sake.tupson

import ProductFixtures.*

class UnionSuite extends munit.FunSuite {
  import UnionSuite.*

  test("read and write scalar unions by trying alternatives and dispatching by runtime type") {
    val number: Id = 42
    val text: Id = "42"
    assertEquals("42".parseJson[Id], number)
    assertEquals("\"42\"".parseJson[Id], text)
    assertEquals(number.toJson(), "42")
    assertEquals(text.toJson(), "\"42\"")
    assertEquals("\"backup\"".parseJson[String | Int], "backup")
    assertEquals("true".parseJson[Boolean | Int], true)

    val third: (Int | String) | Boolean = true
    assertEquals(third.toJson(), "true")
    assertEquals("true".parseJson[(Int | String) | Boolean], third)
  }

  test("compose a scalar union with a derived product") {
    val json = """{"id":"backup"}"""
    val value = JobId("backup")
    assertEquals(json.parseJson[JobId], value)
    assertEquals(value.toJson(), json)

    val error = intercept[ParsingException]("""{"id":false}""".parseJson[JobId])
    assertEquals(error.errors, Seq(ParseError("$.id", "should be Int or String but it is Boolean", Some("false"))))
  }

  test("use mapped value types as union alternatives") {
    val value: Int | Email = Email("ada@example.org")
    val json = "\"ada@example.org\""
    assertEquals(json.parseJson[Int | Email], value)
    assertEquals(value.toJson(), json)
  }

  test("try overlapping scalar alternatives from left to right") {
    assert("42".parseJson[Int | Long].isInstanceOf[Int])
    assert("42".parseJson[Long | Int].isInstanceOf[Long])
    assertEquals("2147483648".parseJson[Int | Long], 2147483648L)
    assertEquals("1.25".parseJson[Int | Double], 1.25)
  }

  test("fall back between overlapping products without retaining rejected errors") {
    val value: First | Second = Second("backup")
    val json = """{"name":"backup"}"""
    assertEquals(json.parseJson[First | Second], value)
    assertEquals(value.toJson(), json)
    assertEquals("""{"id":42,"name":"backup"}""".parseJson[First | Second], First(42))

    val failed = intercept[ParsingException] {
      """{"before":false,"value":{}}""".parseJson[Envelope]
    }
    assertEquals(
      failed.errors,
      Seq(
        ParseError("$.before", "should be Int but it is Boolean", Some("false")),
        ParseError("$.value.id", "is missing"),
        ParseError("$.value.name", "is missing")
      )
    )
  }

  test("report why every alternative failed") {
    def errors[A: JsonRW](json: String) = intercept[ParsingException](json.parseJson[A]).errors
    assertEquals(errors[Int | String]("true"), Seq(ParseError("$", "should be Int or String but it is Boolean", Some("true"))))
    assertEquals(
      errors[Int | String | Boolean]("null"),
      Seq(ParseError("$", "should be Int or String or Boolean but it is Null", Some("null")))
    )
    assertEquals(
      errors[Short | String]("70000"),
      Seq(ParseError("$", "is out of range for Short, or should be String but it is Number", Some("70000")))
    )
    assertEquals(
      errors["a" | "b"]("\"c\""),
      Seq(ParseError("$", "should be literal value 'a' or 'b'", Some("c")))
    )
  }

  test("parse nested unions in time linear in their depth") {
    // Each level is a DeepB, so each union tries DeepA first, which parses the whole rest before missing "a".
    // Without reusing inner results that is 2^depth parses.
    val depth = 250
    val json = """{"x":""" * depth + "null" + ""","b":1}""" * depth
    var value = json.parseJson[DeepB]
    var levels = 0
    while value.x.nonEmpty do {
      levels = levels + 1
      value = value.x.get.asInstanceOf[DeepB]
    }
    assertEquals(levels, depth - 1)

    val missing = intercept[ParsingException]("""{"x":{"x":{"x":null}},"b":1}""".parseJson[DeepB])
    // Both alternatives at $.x fail on the same inner value: its errors are reported once.
    assertEquals(
      missing.errors,
      Seq(
        ParseError("$.x.x.a", "is missing"),
        ParseError("$.x.x.b", "is missing"),
        ParseError("$.x.a", "is missing"),
        ParseError("$.x.b", "is missing")
      )
    )
  }

  test("keep results of different instantiations of a generic union apart") {
    assertEquals("""{"inner":{"v":"s"}}""".parseJson[Outer], Outer(Box[String]("s")))
    assertEquals("""{"inner":{"v":true}}""".parseJson[Outer], Outer(Box[Boolean](true)))
    val error = intercept[ParsingException]("""{"inner":{"v":1.5}}""".parseJson[Outer])
    assertEquals(
      error.errors.map(_.msg),
      Seq(
        "should be Int but it is a decimal number, or should be Boolean but it is Number, " +
          "or should be String but it is Number"
      )
    )
  }

  test("fall back to tagged sums without sharing a reader mark") {
    val value: First | Event = Created(42)
    val json = """{"code":42,"@type":"Created"}"""
    assertEquals(json.parseJson[First | Event], value)
    assertEquals(value.toJson(), """{"@type":"Created","code":42}""")
  }

  test("do not use fallback to hide duplicate keys or malformed JSON") {
    interceptMessage[TupsonException]("Duplicate JSON key at '$.id'") {
      """{"id":1,"id":2,"name":"backup"}""".parseJson[First | Second]
    }
    interceptMessage[TupsonException]("JSON parsing exception") {
      """{"name":"backup","ignored":[1,]}""".parseJson[First | Second]
    }
  }

  test("parse union type") {
    assertEquals("1".parseJson[Int | String | Boolean], 1)
    assertEquals(""" "bla" """.parseJson[Int | String | Boolean], "bla")

    assertEquals(
      """{"str":"str","integer":123}""".parseJson[CaseClass1 | CaseClass2],
      CaseClass1("str", 123)
    )

    assertEquals(
      """{"bla":"c2","c1":{"str":"str","integer":123}}""".parseJson[CaseClass1 | CaseClass2],
      CaseClass2("c2", CaseClass1("str", 123))
    )

    assertEquals("""{ "x": 5 }""".parseJson[(x: Int) | (y: String)], (x = 5))
    assertEquals("""{ "y": "str" }""".parseJson[(x: Int) | (y: String)], (y = "str"))
  }

  test("write union type") {
    locally {
      val value: Int | String = 1
      assertEquals(value.toJson(), """1""")
    }
    locally {
      val value: Int | String = "bla"
      assertEquals(value.toJson(), """ "bla" """.trim)
    }
    locally {
      val value: CaseClass1 | CaseClass2 = CaseClass1("str", 123)
      assertEquals(
        value.toJson(spaces = 0).parseJson[Json],
        """{"str":"str","integer":123}""".parseJson[Json]
      )
    }
    locally {
      val value: CaseClass1 | CaseClass2 | Int = CaseClass2("c2", CaseClass1("str", 123))
      assertEquals(
        value.toJson(spaces = 0).parseJson[Json],
        """{"bla":"c2","c1":{"str":"str","integer":123}}""".parseJson[Json]
      )
    }
  }

  test("report the right alternative's errors at the right path after the left one throws") {
    // The left alternative throws while inside its field x: skipping the unknown key w exceeds
    // the skip nesting limit. The right alternative reads x as Json and fails only on y.
    val deep = "[" * 200 + "]" * 200
    val error = intercept[ParsingException](s"""{"v":{"x":{"w":$deep},"y":"s"}}""".parseJson[Wrapped])
    assertEquals(error.errors.map(_.path), Seq("$.v.y"))
  }

}

object UnionSuite {
  case class Inner(z: Int = 0) derives JsonRW
  case class NarrowX(x: Inner) derives JsonRW
  case class WideX(x: Json, y: Int) derives JsonRW
  case class Wrapped(v: NarrowX | WideX) derives JsonRW

  type Id = Int | String
  case class JobId(id: Id) derives JsonRW
  case class First(id: Int) derives JsonRW
  case class Second(name: String) derives JsonRW
  case class Envelope(before: Int, value: First | Second) derives JsonRW
  case class DeepA(x: Option[DeepA | DeepB], a: Int) derives JsonRW
  case class DeepB(x: Option[DeepA | DeepB], b: Int) derives JsonRW
  case class Box[T](v: Int | T) derives JsonRW
  case class Outer(inner: Box[Boolean] | Box[String]) derives JsonRW

  sealed trait Event derives JsonRW
  case class Created(code: Int) extends Event

  case class Email(value: String)
  object Email {
    given JsonRW[Email] = JsonRW[String].bimap(Email.apply)(_.value)
  }
}
