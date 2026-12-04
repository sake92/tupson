package ba.sake.tupson

import java.io.ByteArrayOutputStream
import java.math.{BigDecimal, BigInteger}
import java.net.URI
import java.nio.charset.StandardCharsets.UTF_8
import java.util.UUID

class ScalarSuite extends munit.FunSuite {

  test("parse primitives") {
    assertEquals("true".parseJson[Boolean], true)
    assertEquals("false".parseJson[Boolean], false)
    val ex = intercept[ParsingException] {
      """5""".parseJson[Boolean]
    }
    assertEquals(
      ex.errors,
      Seq(ParseError("$", "expected Boolean, got 5", Some("5")))
    )

    // https://github.com/scala-js/scala-js/blob/v1.7.1/test-suite/shared/src/test/scala/org/scalajs/testsuite/javalib/lang/FloatTest.scala#L81-L85
    assertEquals("1.233".parseJson[Float], 1.233f)
    assertEquals("1233".parseJson[Float], 1233f)
    intercept[TupsonException] {
      """true""".parseJson[Float]
    }

    assertEquals("123".parseJson[Double], 123.0)
    assertEquals("1.23456789".parseJson[Double], 1.234_567_89d)

    assertEquals("1".parseJson[Int], 1)
    intercept[TupsonException] {
      """5.0""".parseJson[Int]
    }

    assertEquals("1".parseJson[Long], 1L)

    assertEquals(""" "" """.parseJson[String], "")
    assertEquals(""" "abc" """.parseJson[String], "abc")

    assertEquals(""" "a" """.parseJson[Char], 'a')
  }

  test("write primitives") {
    assertEquals(true.toJson(), "true")
    assertEquals(false.toJson(), "false")

    // https://github.com/scala-js/scala-js/blob/v1.7.1/test-suite/shared/src/test/scala/org/scalajs/testsuite/javalib/lang/FloatTest.scala#L81-L85
    assertEquals(1.233f.toJson().substring(0, 5), "1.233")

    assertEquals(1.234_567_89d.toJson(), "1.23456789")

    assertEquals(1.toJson(), "1")

    assertEquals(1L.toJson(), "1")

    assertEquals("".toJson(), "\"\"")
    assertEquals("abc".toJson(), "\"abc\"")

    assertEquals('a'.toJson(), "\"a\"")
  }

  test("parse Long") {
    // https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Number/MAX_SAFE_INTEGER
    // TODO see if JS likes this..
    assertEquals("9007199254740991".parseJson[Long], 9007199254740991L)
    assertEquals("9007199254740992".parseJson[Long], 9007199254740992L)

    assertEquals("-9007199254740991".parseJson[Long], -9007199254740991L)
    assertEquals("-9007199254740992".parseJson[Long], -9007199254740992L)
  }

  test("write Long") {
    // https://developer.mozilla.org/en-US/docs/Web/JavaScript/Reference/Global_Objects/Number/MAX_SAFE_INTEGER
    // TODO see if JS likes this..
    assertEquals(9007199254740991L.toJson(), "9007199254740991")
    assertEquals(9007199254740992L.toJson(), "9007199254740992")

    assertEquals(-9007199254740991L.toJson(), "-9007199254740991")
    assertEquals(-9007199254740992L.toJson(), "-9007199254740992")

    Seq(Long.MinValue, Long.MaxValue).foreach { value =>
      val output = new ByteArrayOutputStream()
      value.writeJson(output, spaces = 0, sort = false)
      assertEquals(new String(output.toByteArray, UTF_8), value.toString)
    }
  }

  test("preserve UUID and URI wire formats") {
    def compare[A: JsonRW](json: String): Unit = {
      val value = json.parseJson[A]
      assertEquals(value.toJson(), json)
    }

    compare[UUID]("\"2d931510-d99f-494a-8c67-87feb05e1594\"")
    compare[URI]("\"https://example.com/a%20b?c=d\"")
    val badUuid = intercept[ParsingException]("\"bad-uuid\"".parseJson[UUID])
    assertEquals(
      badUuid.errors,
      Seq(ParseError("$", "expected UUID like '123e4567-e89b-12d3-a456-426614174000', got \"bad-uuid\"", Some("\"bad-uuid\"")))
    )
    val mismatch = intercept[ParsingException]("123".parseJson[URI])
    assertEquals(mismatch.errors, Seq(ParseError("$", "expected URI, got 123", Some("123"))))
  }

  test("read and write exact decimals without rounding or losing scale") {
    val inputs = Seq("1e3", "1234567890.12345678901234567890", "1." + "0123456789" * 30)
    inputs.foreach { json =>
      val expected = new BigDecimal(json)
      val actual = json.parseJson[BigDecimal]
      assertEquals(actual, expected)
      assertEquals(actual.toJson(), expected.toString)
    }
  }

  test("preserve big integers and reject fraction syntax") {
    val inputs = Seq("42", "-9223372036854775809", "1234567890" * 30)
    inputs.foreach { json =>
      val value = json.parseJson[BigInteger]
      assertEquals(value, new BigInteger(json))
      assertEquals(value.toJson(), json)
    }

    Seq("1.5", "1e0").foreach { input =>
      val error = intercept[ParsingException](input.parseJson[BigInteger])
      assertEquals(error.errors, Seq(ParseError("$", s"expected BigInteger, got $input", Some(input))))
    }
    interceptInvalidJson {
      "01".parseJson[BigInteger]
    }
  }

  test("round-trip scalar values from strings and UTF-8 bytes") {
    def roundTrip[A: JsonRW](value: A): Unit = {
      val json = value.toJson()
      assertEquals(json.parseJson[A], value)
      assertEquals(json.getBytes(UTF_8).parseJson[A], value)
    }

    roundTrip("ž 😃\n\"\\")
    roundTrip('ž')
    roundTrip(false)
    roundTrip(Int.MinValue)
    roundTrip(Long.MaxValue)
    roundTrip(1.233f)
    roundTrip(1.23456789d)
  }

  test("report type mismatches and reject malformed values") {
    val error = intercept[ParsingException]("5".parseJson[Boolean])
    assertEquals(error.errors, Seq(ParseError("$", "expected Boolean, got 5", Some("5"))))

    val nullValue = intercept[ParsingException]("null".parseJson[Int])
    assertEquals(nullValue.errors, Seq(ParseError("$", "expected Int, got null", Some("null"))))
    intercept[ParsingException]("[null]".parseJson[Int])

    Seq("\"\"", "\"ab\"", "\"\\uD83D\\uDE00\"").foreach { input =>
      val error = intercept[ParsingException](input.parseJson[Char])
      // The value is shown as JSON again: "\uD83D\uDE00" as the emoji it encodes.
      assertEquals(error.errors.map(_.msg), Seq(s"expected one character, got ${input.parseJson[String].toJson()}"), input)
    }

    Seq("[1,]", "{\"a\":trux}", "true false").foreach { input =>
      val syntax = intercept[TupsonException](input.parseJson[Boolean])
      assert(syntax.getMessage.startsWith("Invalid JSON"), syntax.getMessage)
    }
  }

  test("limit big numbers like jsoniter: fewer than 308 digits, and a decimal scale within 6178") {
    def error[A: JsonRW](json: String): Seq[ParseError] = intercept[ParsingException](json.parseJson[A]).errors

    assertEquals(("9" * 307).parseJson[BigInteger], new BigInteger("9" * 307))
    assertEquals(("9" * 307).parseJson[BigDecimal], new BigDecimal("9" * 307))
    // Values are shown up to 100 characters.
    assertEquals(error[BigInteger]("9" * 308).map(_.msg), Seq(s"expected BigInteger, got ${"9" * 100} (out of range)"))
    assertEquals(error[BigDecimal]("9" * 308).map(_.msg), Seq(s"expected BigDecimal, got ${"9" * 100} (out of range)"))
    assertEquals(
      error[BigDecimal]("1." + "1" * 307).map(_.msg),
      Seq(s"expected BigDecimal, got 1.${"1" * 98} (out of range)")
    )
    assertEquals("1e6177".parseJson[BigDecimal], new BigDecimal("1e6177"))
    assertEquals("1e-6177".parseJson[BigDecimal], new BigDecimal("1e-6177"))
    assertEquals(error[BigDecimal]("1e6178").map(_.msg), Seq("expected BigDecimal, got 1e6178 (out of range)"))
    assertEquals(
      error[BigDecimal]("1e1000000000"),
      Seq(ParseError("$", "expected BigDecimal, got 1e1000000000 (out of range)", Some("1e1000000000")))
    )
    assertEquals(
      error[BigDecimal]("1e-1000000000").map(_.msg),
      Seq("expected BigDecimal, got 1e-1000000000 (out of range)")
    )
  }

  test("reject numbers too large for Double and Float instead of reading infinity") {
    assertEquals("1.7976931348623157e308".parseJson[Double], Double.MaxValue)
    assertEquals("1e-400".parseJson[Double], 0d)
    val double = intercept[ParsingException]("""[1e400,-1e400]""".parseJson[List[Double]])
    assertEquals(
      double.errors,
      Seq(
        ParseError("$[0]", "expected Double, got 1e400 (out of range)", Some("1e400")),
        ParseError("$[1]", "expected Double, got -1e400 (out of range)", Some("-1e400"))
      )
    )
    val float = intercept[ParsingException]("1e39".parseJson[Float])
    assertEquals(float.errors, Seq(ParseError("$", "expected Float, got 1e39 (out of range)", Some("1e39"))))
  }

  test("report values JSON cannot represent as TupsonException when writing") {
    Seq(Double.NaN, Double.PositiveInfinity, Double.NegativeInfinity).foreach { value =>
      val error = intercept[TupsonException](value.toJson())
      assert(error.getMessage.startsWith("Cannot write JSON: illegal number"), error.getMessage)
    }
    intercept[TupsonException](Float.NaN.toJson())
    intercept[TupsonException](List(1d, Double.NaN).writeJsonArray(ByteArrayOutputStream()))
    intercept[TupsonException](List(Double.NaN).writeJsonLines(ByteArrayOutputStream()))
    intercept[TupsonException](Double.NaN.writeJson(ByteArrayOutputStream()))
    val surrogate = intercept[TupsonException]("a\uD800b".toJson())
    assert(surrogate.getMessage.startsWith("Cannot write JSON: illegal char sequence"), surrogate.getMessage)
  }

  test("report numbers a type cannot hold as value errors") {
    def error[A: JsonRW](json: String): Seq[ParseError] = intercept[ParsingException](json.parseJson[A]).errors

    assertEquals(error[Int]("5.0"), Seq(ParseError("$", "expected Int, got 5.0", Some("5.0"))))
    assertEquals(error[Int]("1e2"), Seq(ParseError("$", "expected Int, got 1e2", Some("1e2"))))
    assertEquals(error[Int]("2147483648"), Seq(ParseError("$", "expected Int, got 2147483648 (out of range)", Some("2147483648"))))
    assertEquals(error[Int]("-2147483649"), Seq(ParseError("$", "expected Int, got -2147483649 (out of range)", Some("-2147483649"))))
    assertEquals(
      error[Long]("9223372036854775808"),
      Seq(ParseError("$", "expected Long, got 9223372036854775808 (out of range)", Some("9223372036854775808")))
    )
    // Malformed numbers are still syntax errors.
    Seq("01", "-", "1.", "1e").foreach { input =>
      val syntax = intercept[TupsonException](input.parseJson[Int])
      assert(syntax.getMessage.startsWith("Invalid JSON"), syntax.getMessage)
    }
  }

  test("report invalid values at their path and keep collecting errors") {
    case class Values(a: Int, b: Long, id: UUID, day: java.time.LocalDate, items: List[Int], c: Int) derives JsonRW
    val json = """{"a":1.5,"b":99999999999999999999,"id":"nope","day":"2024-13-01","items":[1,2147483648],"c":"x"}"""
    val error = intercept[ParsingException](json.parseJson[Values])
    assertEquals(
      error.errors,
      Seq(
        ParseError("$.a", "expected Int, got 1.5", Some("1.5")),
        ParseError("$.b", "expected Long, got 99999999999999999999 (out of range)", Some("99999999999999999999")),
        ParseError("$.id", "expected UUID like '123e4567-e89b-12d3-a456-426614174000', got \"nope\"", Some("\"nope\"")),
        ParseError("$.day", "expected LocalDate like '2024-01-02', got \"2024-13-01\"", Some("\"2024-13-01\"")),
        ParseError("$.items[1]", "expected Int, got 2147483648 (out of range)", Some("2147483648")),
        ParseError("$.c", "expected Int, got \"x\"", Some("\"x\""))
      )
    )
  }

  test("map scalar codecs and preserve validation errors") {
    case class Email(value: String)
    val unchecked = JsonRW[String].bimap(Email.apply)(_.value)
    assertEquals("\"ada\"".parseJson[Email](using unchecked), Email("ada"))

    val email = JsonRW[String].emap { value =>
      if value.contains('@') then Right(Email(value)) else Left("must contain @")
    }(_.value)
    val value = Email("ada@example.org")
    assertEquals(value.toJson()(using email).parseJson[Email](using email), value)

    val invalid = intercept[ParsingException]("\"ada\"".parseJson[Email](using email))
    assertEquals(invalid.errors, Seq(ParseError("$", "must contain @, got \"ada\"", Some("\"ada\""))))
    val mismatch = intercept[ParsingException]("42".parseJson[Email](using email))
    assertEquals(mismatch.errors.map(_.msg), Seq("expected String, got 42"))
  }

  test("parse UUID") {
    assertEquals(
      """ "aff39af5-af24-43a8-a306-457a9f07b1b8" """.parseJson[UUID],
      UUID.fromString("aff39af5-af24-43a8-a306-457a9f07b1b8")
    )
  }

  test("BigDecimal roundtrip exact") {
    val value = BigDecimal("1234567890.12345678901234567890")
    assertEquals(value.toJson(spaces = 0), "1234567890.12345678901234567890")
    assertEquals("1234567890.12345678901234567890".parseJson[BigDecimal], value)
  }

  test("BigDecimal parses exponent form") {
    assertEquals("1e3".parseJson[BigDecimal], BigDecimal("1e3"))
  }

  test("BigDecimal type mismatch") {
    val ex = intercept[ParsingException] {
      "\"abc\"".parseJson[BigDecimal]
    }
    assertEquals(ex.errors, Seq(ParseError("$", "expected BigDecimal, got \"abc\"", Some("\"abc\""))))
  }

  test("BigInteger roundtrip exact") {
    val value = new BigInteger("123456789012345678901234567890")
    assertEquals(value.toJson(spaces = 0), "123456789012345678901234567890")
    assertEquals("123456789012345678901234567890".parseJson[BigInteger], value)
  }

  test("URI roundtrip") {
    assertEquals(URI.create("file:/sdfdsfsdf").toJson(spaces = 0), "\"file:/sdfdsfsdf\"")
    assertEquals("\"file:/sdfdsfsdf\"".parseJson[URI], URI.create("file:/sdfdsfsdf"))
    assertEquals(
      "\"https://example.com/a?b=c\"".parseJson[URI],
      URI.create("https://example.com/a?b=c")
    )
  }

  test("URI type mismatch") {
    val ex = intercept[ParsingException] {
      "123".parseJson[URI]
    }
    assertEquals(ex.errors, Seq(ParseError("$", "expected URI, got 123", Some("123"))))
  }

  test("Short and Byte round-trip and report values out of range") {
    assertEquals(Short.MinValue.toJson().parseJson[Short], Short.MinValue)
    assertEquals(Byte.MaxValue.toJson().parseJson[Byte], Byte.MaxValue)
    val short = intercept[ParsingException]("32768".parseJson[Short])
    assertEquals(short.errors, Seq(ParseError("$", "expected Short, got 32768 (out of range)", Some("32768"))))
    val byte = intercept[ParsingException]("[1.5,-129]".parseJson[List[Byte]])
    assertEquals(
      byte.errors,
      Seq(
        ParseError("$[0]", "expected Byte, got 1.5", Some("1.5")),
        ParseError("$[1]", "expected Byte, got -129 (out of range)", Some("-129"))
      )
    )
  }

  test("Scala BigDecimal and BigInt read exactly, within jsoniter's limits") {
    val decimal = "1." + "0123456789" * 30
    assertEquals(decimal.parseJson[scala.math.BigDecimal], scala.math.BigDecimal(decimal))
    assertEquals(decimal.parseJson[scala.math.BigDecimal].toJson(), decimal)
    assertEquals(("9" * 307).parseJson[BigInt], BigInt("9" * 307))
    assertEquals(BigInt("-123456789012345678901234567890").toJson(), "-123456789012345678901234567890")
    assertEquals(
      intercept[ParsingException]("1e1000000000".parseJson[scala.math.BigDecimal]).errors.map(_.msg),
      Seq("expected BigDecimal, got 1e1000000000 (out of range)")
    )
    assertEquals(
      intercept[ParsingException]("1.5".parseJson[BigInt]).errors.map(_.msg),
      Seq("expected BigInt, got 1.5")
    )
  }
}
