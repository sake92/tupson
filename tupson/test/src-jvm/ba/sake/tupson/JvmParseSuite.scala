package ba.sake.tupson

import java.net.*
import java.util.*

class JvmParseSuite extends munit.FunSuite {

  test("parse URI strictness (JVM)") {
    val error = intercept[ParsingException] {
      """ "/?cmd=200&json={port:1,state:1}" """.parseJson[URI]
    }
    assertEquals(error.errors.map(_.msg), Seq("should be a valid URI"))
  }

  test("parse URL") {
    intercept[ParsingException] {
      """ "/?cmd=200&json={port:1,state:1}" """.parseJson[URL]
    }
    assertEquals(""" "file:/sdfdsfsdf" """.parseJson[URL], URL("file:/sdfdsfsdf"))
  }

  test("Currency roundtrip") {
    assertEquals(Currency.getInstance("EUR").toJson(spaces = 0), "\"EUR\"")
    assertEquals("\"EUR\"".parseJson[Currency], Currency.getInstance("EUR"))
  }

  test("Currency unknown code is a value error") {
    val error = intercept[ParsingException]("\"XXXZZZ\"".parseJson[Currency])
    assertEquals(error.errors, Seq(ParseError("$", "should be a valid Currency", Some("\"XXXZZZ\""))))
  }

  test("Locale roundtrip") {
    assertEquals(Locale.US.toJson(spaces = 0), "\"en-US\"")
    assertEquals("\"en-US\"".parseJson[Locale], Locale.US)
    assertEquals("\"sr-BA\"".parseJson[Locale], Locale.forLanguageTag("sr-BA"))
  }

}
