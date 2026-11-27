package consumer

import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import java.nio.charset.StandardCharsets.UTF_8
import ba.sake.tupson.{*, given}

class PublicApiSuite extends munit.FunSuite {
  import PublicApiSuite.*

  test("derive and use a codec from a consumer package") {
    val value = """{"name":"backup"}""".parseJson[Job]
    assertEquals(value, Job("backup", 3))
    assertEquals(value.toJson(), """{"name":"backup","retries":3}""")
  }

  test("resolve list and sequence codecs through a contravariant writer") {
    def writeBody[A: BodyWriter](value: A): String = summon[BodyWriter[A]].write(value)

    val jobs = List(Job("backup", 3))
    val sequence: Seq[Job] = Vector(Job("backup", 3))
    val expected = """[{"name":"backup","retries":3}]"""
    assertEquals(writeBody(jobs), expected)
    assertEquals(writeBody(sequence), expected)
  }

  test("keep raw codec construction internal") {
    val errors = compileErrors("new ba.sake.tupson.JsonRW[Int]() {}")
    assert(errors.contains("constructor JsonRW cannot be accessed"), errors)
  }

  test("parse a product whose codec callback parses nested JSON") {
    val json = """{"count":"42","name":"backup"}"""
    val bytes = json.getBytes(UTF_8)
    val expected = NestedJob(JsonCount(42), "backup")
    assertEquals(json.parseJson[NestedJob], expected)
    assertEquals(bytes.parseJson[NestedJob], expected)
    assertEquals(new ByteArrayInputStream(bytes).parseJson[NestedJob], expected)
  }

  test("write a product whose codec callback writes nested JSON") {
    val value = NestedJob(JsonCount(42), "backup")
    val expected = """{"count":"42","name":"backup"}"""
    assertEquals(value.toJson(), expected)
    val out = new ByteArrayOutputStream
    value.writeJson(out)
    assertEquals(new String(out.toByteArray, UTF_8), expected)
  }
}

object PublicApiSuite {
  case class Job(name: String, retries: Int = 3) derives JsonRW

  case class JsonCount(value: Int)
  object JsonCount {
    given JsonRW[JsonCount] =
      JsonRW[String].bimap(json => JsonCount(json.parseJson[Int]))(_.value.toJson())
  }

  case class NestedJob(count: JsonCount, name: String) derives JsonRW
}

private trait BodyWriter[-A] {
  def write(value: A): String
}

private object BodyWriter {
  given [A: JsonRW]: BodyWriter[A] with {
    def write(value: A): String = value.toJson()
  }
}
