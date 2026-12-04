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

  test("wrong JSON types name the path, the expected type and the found value") {
    assertEquals(
      message[User]("""{"name":1,"age":1}"""),
      "Key '$.name' with value '1' should be String but it is Number"
    )
    assertEquals(
      message[User]("""{"name":"a","age":"1"}"""),
      """Key '$.age' with value '"1"' should be Int but it is String"""
    )
    assertEquals(message[User]("""{"name":{},"age":1}"""), "Key '$.name' should be String but it is Object")
    assertEquals(message[User]("""[{"name":"a","age":1}]"""), "Key '$' should be Object but it is Array")
    assertEquals(message[List[User]]("""{"name":"a","age":1}"""), "Key '$' should be List but it is Object")
    assertEquals(
      message[Flags]("""{"enabled":"true"}"""),
      """Key '$.enabled' with value '"true"' should be Boolean but it is String"""
    )
  }

  test("numbers name decimals and out-of-range values") {
    assertEquals(
      message[User]("""{"name":"a","age":1.5}"""),
      "Key '$.age' with value '1.5' should be Int but it is a decimal number"
    )
    assertEquals(
      message[User]("""{"name":"a","age":3000000000}"""),
      "Key '$.age' with value '3000000000' is out of range for Int"
    )
  }

  test("null is a wrong type outside Option, even for fields with defaults") {
    assertEquals(
      message[User]("""{"name":null,"age":1}"""),
      "Key '$.name' with value 'null' should be String but it is Null"
    )
    assertEquals(
      message[Settings]("""{"role":null}"""),
      "Key '$.role' with value 'null' should be String but it is Null"
    )
    assertEquals(message[Settings]("""{"tags":null}"""), "Key '$.tags' with value 'null' should be List but it is Null")
    assertEquals(message[List[Int]]("[1,null]"), "Key '$[1]' with value 'null' should be Int but it is Null")
    assertEquals("""{"name":"a","nick":null}""".parseJson[Profile], Profile("a", None))
    assertEquals("""{"name":"a"}""".parseJson[Profile], Profile("a", None))
  }

  test("missing fields are listed together, and keys are case-sensitive") {
    assertEquals(message[User]("{}"), "Key '$.name' is missing; Key '$.age' is missing")
    assertEquals(message[User]("""{"Name":"a","age":1}"""), "Key '$.name' is missing")
  }

  test("errors in collections name the item") {
    assertEquals(
      message[List[User]]("""[{"name":"a","age":"x"},{"age":2}]"""),
      """Key '$[0].age' with value '"x"' should be Int but it is String; Key '$[1].name' is missing"""
    )
    assertEquals(
      message[Map[String, Int]]("""{"a":1,"b":"2"}"""),
      """Key '$.b' with value '"2"' should be Int but it is String"""
    )
  }

  test("enums and type tags list the valid names, case-sensitively") {
    assertEquals(message[Color]("\"red\""), """Key '$' with value '"red"' should be one of 'Red', 'DarkBlue'""")
    assertEquals(message[Color]("\"\""), """Key '$' with value '""' should be one of 'Red', 'DarkBlue'""")
    assertEquals(message[Color]("0"), "Key '$' with value '0' should be String but it is Number")
    assertEquals(
      message[Pet]("""{"@type":"cat","name":"x"}"""),
      """Key '$.@type' with value '"cat"' should be one of 'Cat', 'Fish'"""
    )
    assertEquals(message[Pet]("""{"name":"x"}"""), "Key '$.@type' is missing")
  }

  test("string values that don't parse show an example of the expected form") {
    assertEquals(
      message[Instant]("\"2024-01-02T03:04:05\""),
      """Key '$' with value '"2024-01-02T03:04:05"' should be a valid Instant, like '2024-01-02T03:04:05Z'"""
    )
    assertEquals(
      message[LocalDate]("\"02/01/2024\""),
      """Key '$' with value '"02/01/2024"' should be a valid LocalDate, like '2024-01-02'"""
    )
    assertEquals(
      message[LocalDateTime]("\"2024-01-02 03:04:05\""),
      """Key '$' with value '"2024-01-02 03:04:05"' should be a valid LocalDateTime, like '2024-01-02T03:04:05'"""
    )
    assertEquals(
      message[OffsetDateTime]("\"2024-01-02T03:04:05\""),
      """Key '$' with value '"2024-01-02T03:04:05"' should be a valid OffsetDateTime, like '2024-01-02T03:04:05+01:00'"""
    )
    assertEquals(
      message[ZonedDateTime]("\"2024-01-02T03:04:05\""),
      """Key '$' with value '"2024-01-02T03:04:05"' should be a valid ZonedDateTime, like '2024-01-02T03:04:05+01:00[Europe/Paris]'"""
    )
    assertEquals(
      message[Duration]("\"90 minutes\""),
      """Key '$' with value '"90 minutes"' should be a valid Duration, like 'PT1H30M'"""
    )
    assertEquals(
      message[UUID]("\"not-a-uuid\""),
      """Key '$' with value '"not-a-uuid"' should be a valid UUID, like '123e4567-e89b-12d3-a456-426614174000'"""
    )
    assertEquals(
      message[Instant]("1704164645000"),
      "Key '$' with value '1704164645000' should be Instant, like '2024-01-02T03:04:05Z', but it is Number"
    )
    assertEquals(
      message[Duration]("5400"),
      "Key '$' with value '5400' should be Duration, like 'PT1H30M', but it is Number"
    )
    assertEquals(
      message[UUID]("null"),
      "Key '$' with value 'null' should be UUID, like '123e4567-e89b-12d3-a456-426614174000', but it is Null"
    )
  }

  test("unions name every alternative, with examples") {
    assertEquals(
      message[Instant | Int]("true"),
      "Key '$' with value 'true' should be Instant, like '2024-01-02T03:04:05Z', or Int but it is Boolean"
    )
  }

  test("custom types: emap shows the value, bimap reports exceptions, withName and withExample describe the type") {
    assertEquals(message[Email]("\"amira\""), """Key '$' with value '"amira"' must contain @""")
    assertEquals(
      message[Port]("70000"),
      "Key '$' with value '70000' is invalid: requirement failed: should be a port number"
    )
    assertEquals(
      message[Email]("42"),
      "Key '$' with value '42' should be Email, like 'amira@example.com', but it is Number"
    )
    assertEquals(message[Port]("\"80\""), """Key '$' with value '"80"' should be Port but it is String""")
    // Errors in custom types are collected with the other errors, at their paths.
    assertEquals(
      message[Contact]("""{"email":"amira","port":0}"""),
      """Key '$.email' with value '"amira"' must contain @; """ +
        "Key '$.port' with value '0' is invalid: requirement failed: should be a port number"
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
      "Key '$' with value '42' should be String, like 'amira@example.com', but it is Number"
    )
    // An example replaces the one a built-in codec has.
    val day = JsonRW[java.time.LocalDate].withExample("2026-12-31")
    assertEquals(
      intercept[ParsingException]("1".parseJson[java.time.LocalDate](using day)).getMessage,
      "Key '$' with value '1' should be LocalDate, like '2026-12-31', but it is Number"
    )
    val renamed = JsonRW[String].withName("Email").withExample("a@b.c").withName("Login")
    assertEquals(
      intercept[ParsingException]("true".parseJson[String](using renamed)).getMessage,
      "Key '$' with value 'true' should be Login, like 'a@b.c', but it is Boolean"
    )
    // Any codec: a derived product, and the value still parses through it.
    val contact = summon[JsonRW[Contact]].withName("Contact")
    assertEquals(
      intercept[ParsingException]("[]".parseJson[Contact](using contact)).getMessage,
      "Key '$' should be Contact but it is Array"
    )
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
  sealed trait Pet derives JsonRW
  case class Cat(name: String) extends Pet
  case object Fish extends Pet
}
