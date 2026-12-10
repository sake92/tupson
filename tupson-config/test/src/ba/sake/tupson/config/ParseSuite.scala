package ba.sake.tupson.config

import org.ekrich.config.ConfigFactory
import ba.sake.tupson.{*, given}

// Runs on every platform: parses HOCON from a string, which needs no files, resources or system properties.
class ParseSuite extends munit.FunSuite {

  test("parseConfig from string") {
    val config = ConfigFactory
      .parseString("""
        name = "app"
        port = 7777
        ratio = 0.5
        seq = [a, "b", c]
        nested { enabled = true }
        poly { what = "Poly2", x = 123 }
      """)
      .parseConfig[StringConf]
    assertEquals(
      config,
      StringConf("app", 7777, 0.5, Seq("a", "b", "c"), Nested(true), TestConfPoly.Poly2(123))
    )
  }

  test("parseConfig resolves substitutions") {
    val config = ConfigFactory
      .parseString("""
        base = 7000
        name = "app"
        port = ${base}
        ratio = 1
        seq = []
        nested { enabled = false }
        poly { what = "Poly1" }
      """)
      .resolve()
      .parseConfig[StringConf]
    assertEquals(config.port, 7000)
  }

  test("parseConfig turns numeric-looking strings into numbers") {
    val config = ConfigFactory
      .parseString("""
        name = "app"
        port = "1234"
        ratio = "2.5"
        seq = []
        nested { enabled = true }
        poly { what = "Poly1" }
      """)
      .parseConfig[StringConf]
    assertEquals((config.port, config.ratio), (1234, 2.5))
  }

  test("parseConfig reports missing fields") {
    val ex = intercept[ParsingException] {
      ConfigFactory.parseString("name = app").parseConfig[StringConf]
    }
    assert(ex.errors.map(_.path).contains("$.port"), ex.errors)
  }

}

case class StringConf(
    name: String,
    port: Int,
    ratio: Double,
    seq: Seq[String],
    nested: Nested,
    poly: TestConfPoly
) derives JsonRW

case class Nested(enabled: Boolean) derives JsonRW

@discriminator("what")
enum TestConfPoly derives JsonRW:
  case Poly1()
  case Poly2(x: Int)
