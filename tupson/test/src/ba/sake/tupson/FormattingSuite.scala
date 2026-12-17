package ba.sake.tupson

import ProductFixtures.*

class FormattingSuite extends munit.FunSuite {

  test("write compact by default and allow pretty sorted output") {
    assertEquals(
      CaseClass1("str", 123).toJson(spaces = 2, sort = true),
      """{
        |  "integer": 123,
        |  "str": "str"
        |}""".stripMargin
    )
    assertEquals(
      CaseClass1("str", 123).toJson(),
      """{"str":"str","integer":123}"""
    )
  }

  test("write custom spaced output") {
    assertEquals(
      Seq(CaseClass1("str", 123), CaseClass1("x", 456)).toJson(spaces = 4, sort = true),
      """[
        |    {
        |        "integer": 123,
        |        "str": "str"
        |    },
        |    {
        |        "integer": 456,
        |        "str": "x"
        |    }
        |]""".stripMargin
    )
  }

  test("write explicit unsorted output") {
    assertEquals(
      CaseClass1("str", 123).toJson(spaces = 2, sort = false),
      """{
        |  "str": "str",
        |  "integer": 123
        |}""".stripMargin
    )
    assertEquals(
      CaseClass1("str", 123).toJson(spaces = 0, sort = false),
      """{"str":"str","integer":123}"""
    )
  }

  test("normalize negative spaces to dense output") {
    assertEquals(
      CaseClass2("c2", CaseClass1("str", 123)).toJson(spaces = -5),
      CaseClass2("c2", CaseClass1("str", 123)).toJson(spaces = 0)
    )
  }

  test("dropNone leaves out None fields that read back as None") {
    import FormattingSuite.*
    val empty = Contact("ada", None, None, Some(None), None, Inner(None), Wrapper(None))
    assertEquals(
      empty.toJson(),
      """{"name":"ada","email":null,"phone":null,"nested":null,"port":null,"inner":{"note":null},"maybe":null}"""
    )
    // email and phone read back as None; a None port would read back as its default Some(8080), and the flattened
    // maybe as its default Wrapper(Some(1)), so they stay. A Some(None) is written as null and kept.
    val dropped = empty.toJson(dropNone = true)
    assertEquals(dropped, """{"name":"ada","nested":null,"port":null,"inner":{},"maybe":null}""")
    assertEquals(dropped.parseJson[Contact], empty.copy(nested = None))
    assertEquals(empty.copy(nested = None).toJson(dropNone = true).parseJson[Contact], empty.copy(nested = None))
    // Some values and sorting are unaffected.
    val full = Contact("ada", Some("a@b.c"), Some("1"), Some(Some(1)), Some(1), Inner(Some("x")), Wrapper(Some(2)))
    assertEquals(full.toJson(dropNone = true), full.toJson())
    assertEquals(empty.toJson(sort = true, dropNone = true), """{"inner":{},"maybe":null,"name":"ada","nested":null,"port":null}""")
    // Named tuples drop None members too, since a missing key reads back as None.
    val tuple: (name: String, email: Option[String], nested: Option[Option[Int]]) = (name = "ada", email = None, nested = Some(None))
    assertEquals(tuple.toJson(), """{"name":"ada","email":null,"nested":null}""")
    assertEquals(tuple.toJson(dropNone = true), """{"name":"ada","nested":null}""")
    assertEquals(tuple.toJson(dropNone = true).parseJson[(name: String, email: Option[String], nested: Option[Option[Int]])], (name = "ada", email = None, nested = None))
    // Streams and lines too.
    val out = new java.io.ByteArrayOutputStream
    List(Inner(None)).writeJsonLines(out, dropNone = true)
    assertEquals(out.toString("UTF-8"), "{}\n")
  }

  test("WriteOptions write the same as the matching parameters") {
    import FormattingSuite.*
    val value = Contact("ada", None, None, Some(None), None, Inner(None), Wrapper(None))
    val options = WriteOptions.default.withSpaces(2).withSort(true).withDropNone(true)
    assertEquals(options.toString, "WriteOptions(spaces = 2, sort = true, dropNone = true)")
    assertEquals(value.toJson(WriteOptions.default), value.toJson())
    assertEquals(value.toJson(options), value.toJson(spaces = 2, sort = true, dropNone = true))

    def written(write: java.io.OutputStream => Unit): String = {
      val out = new java.io.ByteArrayOutputStream
      write(out)
      out.toString("UTF-8")
    }
    assertEquals(written(value.writeJson(_, options)), value.toJson(options))
    assertEquals(written(List(value, value).writeJsonArray(_, options)), List(value, value).toJson(options))
    // NDJSON ignores spaces: each value stays on one line.
    assertEquals(
      written(List(value, value).writeJsonLines(_, options)),
      written(List(value, value).writeJsonLines(_, sort = true, dropNone = true))
    )
  }
}

object FormattingSuite {
  case class Inner(note: Option[String]) derives JsonRW
  case class Wrapper(maybe: Option[Int])
  case class Contact(
      name: String,
      email: Option[String],
      phone: Option[String] = None,
      nested: Option[Option[Int]],
      port: Option[Int] = Some(8080),
      inner: Inner,
      @flatten wrapper: Wrapper = Wrapper(Some(1))
  ) derives JsonRW
}
