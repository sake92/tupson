package ba.sake.tupson

import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets.UTF_8
import java.time.*
import java.util.UUID

// The exact messages users see for everyday mistakes: they should say where, what was expected, and what was found.
class ErrorMessageSuite extends munit.FunSuite {
  import ErrorMessageSuite.*

  private def message[A: JsonRW](json: String)(using munit.Location): String =
    intercept[TupsonException](json.parseJson[A]).getMessage

  test("wrong JSON types name the path, the expected type and the value found") {
    assertEquals(message[User]("""{"name":1,"age":1}"""), "$.name: expected String, got 1")
    assertEquals(message[User]("""{"name":"a","age":"1"}"""), """$.age: expected Int, got "1"""")
    assertEquals(message[User]("""{"name":{},"age":1}"""), "$.name: expected String, got an object")
    assertEquals(message[User]("""[{"name":"a","age":1}]"""), "$: expected Object, got an array")
    assertEquals(message[List[User]]("""{"name":"a","age":1}"""), "$: expected List, got an object")
    assertEquals(message[Flags]("""{"enabled":"true"}"""), """$.enabled: expected Boolean, got "true"""")
  }

  test("numbers name decimals and out-of-range values") {
    assertEquals(message[User]("""{"name":"a","age":1.5}"""), "$.age: expected Int, got 1.5")
    assertEquals(message[User]("""{"name":"a","age":3000000000}"""), "$.age: expected Int, got 3000000000 (out of range)")
  }

  test("null is a wrong type outside Option, even for fields with defaults") {
    assertEquals(message[User]("""{"name":null,"age":1}"""), "$.name: expected String, got null")
    assertEquals(message[Settings]("""{"role":null}"""), "$.role: expected String, got null")
    assertEquals(message[Settings]("""{"tags":null}"""), "$.tags: expected List, got null")
    assertEquals(message[List[Int]]("[1,null]"), "$[1]: expected Int, got null")
    assertEquals("""{"name":"a","nick":null}""".parseJson[Profile], Profile("a", None))
    assertEquals("""{"name":"a"}""".parseJson[Profile], Profile("a", None))
  }

  test("missing fields are listed together, and keys are case-sensitive") {
    assertEquals(message[User]("{}"), "$.name: missing; $.age: missing")
    assertEquals(message[User]("""{"Name":"a","age":1}"""), "$.name: missing")
  }

  test("errors in collections name the item") {
    assertEquals(
      message[List[User]]("""[{"name":"a","age":"x"},{"age":2}]"""),
      """$[0].age: expected Int, got "x"; $[1].name: missing"""
    )
    assertEquals(message[Map[String, Int]]("""{"a":1,"b":"2"}"""), """$.b: expected Int, got "2"""")
  }

  test("enums and type tags list the valid names, and suggest a close one") {
    assertEquals(message[Color]("\"red\""), """$: expected one of "Red", "DarkBlue", got "red" (did you mean "Red"?)""")
    assertEquals(message[Color]("\"Dark\""), """$: expected one of "Red", "DarkBlue", got "Dark" (did you mean "DarkBlue"?)""")
    assertEquals(message[Color]("\"Purple\""), """$: expected one of "Red", "DarkBlue", got "Purple"""")
    assertEquals(message[Color]("\"\""), """$: expected one of "Red", "DarkBlue", got """"")
    assertEquals(message[Color]("0"), "$: expected String, got 0")
    assertEquals(
      message[Pet]("""{"@type":"cat","name":"x"}"""),
      """$.@type: expected one of "Cat", "Fish", got "cat" (did you mean "Cat"?)"""
    )
    assertEquals(message[Pet]("""{"name":"x"}"""), "$.@type: missing")
    // Short words get suggestions only one edit away: "Cow" is two from "Cat".
    assertEquals(message[Pet]("""{"@type":"Cow"}"""), """$.@type: expected one of "Cat", "Fish", got "Cow"""")
  }

  test("long lists of names show five, and equally close names are all suggested") {
    assertEquals(
      message[Planet]("\"Mars\""),
      """$: expected one of "Mercury", "Venus", "Earth", "Mars2", "Jupiter", … (3 more), got "Mars" (did you mean "Mars2"?)"""
    )
    assertEquals(
      message[Planet]("\"Satun\""),
      """$: expected one of "Mercury", "Venus", "Earth", "Mars2", "Jupiter", … (3 more), got "Satun" (did you mean "Saturn"?)"""
    )
    assertEquals(
      message[Planet]("\"Uranos\""),
      """$: expected one of "Mercury", "Venus", "Earth", "Mars2", "Jupiter", … (3 more), got "Uranos" """ +
        """(did you mean "Uranus" or "Uranis"?)"""
    )
  }

  test("string values that don't parse show an example of the expected form") {
    assertEquals(
      message[Instant]("\"2024-01-02T03:04:05\""),
      """$: expected Instant like '2024-01-02T03:04:05Z', got "2024-01-02T03:04:05""""
    )
    assertEquals(message[LocalDate]("\"02/01/2024\""), """$: expected LocalDate like '2024-01-02', got "02/01/2024"""")
    assertEquals(
      message[LocalDateTime]("\"2024-01-02 03:04:05\""),
      """$: expected LocalDateTime like '2024-01-02T03:04:05', got "2024-01-02 03:04:05""""
    )
    assertEquals(
      message[OffsetDateTime]("\"2024-01-02T03:04:05\""),
      """$: expected OffsetDateTime like '2024-01-02T03:04:05+01:00', got "2024-01-02T03:04:05""""
    )
    assertEquals(
      message[ZonedDateTime]("\"2024-01-02T03:04:05\""),
      """$: expected ZonedDateTime like '2024-01-02T03:04:05+01:00[Europe/Paris]', got "2024-01-02T03:04:05""""
    )
    assertEquals(message[Duration]("\"90 minutes\""), """$: expected Duration like 'PT1H30M', got "90 minutes"""")
    assertEquals(
      message[UUID]("\"not-a-uuid\""),
      """$: expected UUID like '123e4567-e89b-12d3-a456-426614174000', got "not-a-uuid""""
    )
    assertEquals(message[Instant]("1704164645000"), "$: expected Instant like '2024-01-02T03:04:05Z', got 1704164645000")
    assertEquals(message[Duration]("5400"), "$: expected Duration like 'PT1H30M', got 5400")
    assertEquals(message[UUID]("null"), "$: expected UUID like '123e4567-e89b-12d3-a456-426614174000', got null")
  }

  test("unions name every alternative, with examples") {
    assertEquals(message[Instant | Int]("true"), "$: expected Instant like '2024-01-02T03:04:05Z' or Int, got true")
  }

  test("custom types: emap shows the value, bimap reports exceptions, withName and withExample describe the type") {
    assertEquals(message[Email]("\"amira\""), """$: must contain @, got "amira"""")
    assertEquals(message[Port]("70000"), "$: requirement failed: should be a port number, got 70000")
    assertEquals(message[Email]("42"), "$: expected Email like 'amira@example.com', got 42")
    assertEquals(message[Port]("\"80\""), """$: expected Port, got "80"""")
    // Errors in custom types are collected with the other errors, at their paths.
    assertEquals(
      message[Contact]("""{"email":"amira","port":0}"""),
      """$.email: must contain @, got "amira"; $.port: requirement failed: should be a port number, got 0"""
    )
    assertEquals(
      """{"email":"amira@example.com","port":80}""".parseJson[Contact],
      Contact(Email("amira@example.com"), Port(80))
    )
  }

  test("withExample alone keeps the source type's name, and the last call wins") {
    val email = JsonRW[String].withExample("amira@example.com")
    assertEquals(
      intercept[ParsingException]("42".parseJson[String](using email)).getMessage,
      "$: expected String like 'amira@example.com', got 42"
    )
    // An example replaces the one a built-in codec has.
    val day = JsonRW[java.time.LocalDate].withExample("2026-12-31")
    assertEquals(
      intercept[ParsingException]("1".parseJson[java.time.LocalDate](using day)).getMessage,
      "$: expected LocalDate like '2026-12-31', got 1"
    )
    val renamed = JsonRW[String].withName("Email").withExample("a@b.c").withName("Login")
    assertEquals(
      intercept[ParsingException]("true".parseJson[String](using renamed)).getMessage,
      "$: expected Login like 'a@b.c', got true"
    )
    // Any codec: a derived product, and the value still parses through it.
    val contact = summon[JsonRW[Contact]].withName("Contact")
    assertEquals(intercept[ParsingException]("[]".parseJson[Contact](using contact)).getMessage, "$: expected Contact, got an array")
    assertEquals(
      """{"email":"a@b.c","port":1}""".parseJson[Contact](using contact),
      Contact(Email("a@b.c"), Port(1))
    )
    assertEquals(Contact(Email("a@b.c"), Port(1)).toJson()(using contact), """{"email":"a@b.c","port":1}""")
  }

  test("invalid JSON shows the byte and the input around it") {
    assertEquals(
      message[User]("""{"name":"a","age":1,}"""),
      """|Invalid JSON at byte 20: expected '"'
         |  {"name":"a","age":1,}
         |                      ^""".stripMargin
    )
    assertEquals(
      message[User]("""{'name':'a','age':1}"""),
      """|Invalid JSON at byte 1: expected '"'
         |  {'name':'a','age':1}
         |   ^""".stripMargin
    )
    assertEquals(
      message[User]("""{"name":"a","age":"""),
      """|Invalid JSON at byte 18: unexpected end of input
         |  {"name":"a","age":
         |                    ^""".stripMargin
    )
    assertEquals(message[User](""), "Invalid JSON at byte 0: unexpected end of input")
    assertEquals(message[User]("   "), "Invalid JSON at byte 3: unexpected end of input")
  }

  test("invalid JSON in long input shows only the nearby part, on one line") {
    val json = s"""{"name":"${"x" * 100}",\n"age":1 2}"""
    assertEquals(
      message[User](json),
      s"""|Invalid JSON at byte 120: expected '}' or ','
          |  ...${"x" * 29}", "age":1 2}
          |                                             ^""".stripMargin
    )
  }

  test("invalid JSON from a stream names the byte") {
    val input = new ByteArrayInputStream("""{"name":"a",}""".getBytes(UTF_8))
    assertEquals(intercept[TupsonException](input.parseJson[User]).getMessage, "Invalid JSON at byte 12: expected '\"'")
  }

  test("skip a UTF-8 byte order mark") {
    val json = """{"name":"a","age":1}"""
    val bom = Array(0xef.toByte, 0xbb.toByte, 0xbf.toByte)
    assertEquals(("\uFEFF" + json).parseJson[User], User("a", 1))
    assertEquals((bom ++ json.getBytes(UTF_8)).parseJson[User], User("a", 1))
    assertEquals(new ByteArrayInputStream(bom ++ json.getBytes(UTF_8)).parseJson[User], User("a", 1))
    assertEquals(new ByteArrayInputStream(bom ++ "[1,2]".getBytes(UTF_8)).parseJsonArray[Int].toList, List(1, 2))
    // Only at the start, and only once.
    assertEquals(
      message[User]("\uFEFF\uFEFF" + json),
      "Invalid JSON at byte 0: expected JSON value\n  \uFEFF{\"name\":\"a\",\"age\"...\n  ^"
    )
    interceptInvalidJson((" \uFEFF" + json).parseJson[User])
    assertEquals(new ByteArrayInputStream(bom).available(), 3)
    interceptInvalidJson(new ByteArrayInputStream(bom).parseJson[User])
  }
}

object ErrorMessageSuite {
  case class Email(value: String)
  object Email {
    given JsonRW[Email] = JsonRW[String]
      .emap(value => if value.contains('@') then Right(Email(value)) else Left("must contain @"))(_.value)
      .withName("Email")
      .withExample("amira@example.com")
  }
  case class Port(value: Int) {
    require(value > 0 && value < 65536, "should be a port number")
  }
  object Port {
    given JsonRW[Port] = JsonRW[Int].bimap(Port(_))(_.value).withName("Port")
  }
  case class Contact(email: Email, port: Port) derives JsonRW
  case class User(name: String, age: Int) derives JsonRW
  case class Profile(name: String, nick: Option[String]) derives JsonRW
  case class Settings(role: String = "user", tags: List[String] = Nil) derives JsonRW
  case class Flags(enabled: Boolean) derives JsonRW
  enum Color derives JsonRW { case Red, DarkBlue }
  enum Planet derives JsonRW { case Mercury, Venus, Earth, Mars2, Jupiter, Saturn, Uranus, Uranis }
  sealed trait Pet derives JsonRW
  case class Cat(name: String) extends Pet
  case object Fish extends Pet
}
