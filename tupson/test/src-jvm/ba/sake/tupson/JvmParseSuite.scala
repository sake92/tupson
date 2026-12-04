package ba.sake.tupson

import java.net.*
import java.util.*

class JvmParseSuite extends munit.FunSuite {

  test("parse URI strictness (JVM)") {
    val error = intercept[ParsingException] {
      """ "/?cmd=200&json={port:1,state:1}" """.parseJson[URI]
    }
    assertEquals(error.errors.map(_.msg), Seq("expected URI, got \"/?cmd=200&json={port:1,state:1}\""))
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
    assertEquals(error.errors, Seq(ParseError("$", "expected Currency, got \"XXXZZZ\"", Some("\"XXXZZZ\""))))
  }

  test("Locale roundtrip") {
    assertEquals(Locale.US.toJson(spaces = 0), "\"en-US\"")
    assertEquals("\"en-US\"".parseJson[Locale], Locale.US)
    assertEquals("\"sr-BA\"".parseJson[Locale], Locale.forLanguageTag("sr-BA"))
  }

  test("parse at the nesting limit on a 512KB stack") {
    case class Tree(v: Int = 0, kids: scala.List[Tree] = Nil) derives JsonRW
    // Each level enters a field and an index; the innermost node's empty kids enters one more field.
    val levels = TupsonReader.maxDepth / 2 - 1
    val tree = """{"v":1,"kids":[""" * levels + """{"kids":[]}""" + "]}" * levels
    val arrays = "[" * (TupsonReader.maxDepth + 1) + "]" * (TupsonReader.maxDepth + 1)
    var failure: Throwable = null
    val thread = Thread(
      null,
      () =>
        try {
          tree.parseJson[Tree]
          arrays.parseJson[Json]
        } catch { case e: Throwable => failure = e }, "small-stack",
      512 * 1024
    )
    thread.start()
    thread.join()
    assertEquals(failure, null)
  }

  test("read and write Year as Java does, keeping values written before readable") {
    Seq(java.time.Year.of(0), java.time.Year.of(-1), java.time.Year.of(999), java.time.Year.of(10000)).foreach { year =>
      assertEquals(year.toJson(), s"\"$year\"")
      assertEquals(year.toJson().parseJson[java.time.Year], year)
    }
  }
}
