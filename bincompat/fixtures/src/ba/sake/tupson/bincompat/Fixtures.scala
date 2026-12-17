package ba.sake.tupson.bincompat

import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import java.nio.charset.StandardCharsets.UTF_8
import java.time.LocalDate
import java.util.UUID
import ba.sake.tupson.{*, given}

/* Compiled against the last Tupson release only (see deder.pkl), so every derived codec and every call below is
 * bytecode from that release. The bincompat-test module runs it with the current Tupson. */

case class Item(name: String, qty: Int = 1, note: Option[String] = None) derives JsonRW

case class Order(
    id: UUID,
    date: LocalDate,
    items: List[Item],
    tags: Set[String] = Set.empty,
    meta: Map[String, Int] = Map.empty,
    nested: Option[Option[Int]] = None
) derives JsonRW

// More than 12 fields: derived with the array-slot code path.
case class Wide(
    f1: Int = 1,
    f2: Int = 2,
    f3: Int = 3,
    f4: Int = 4,
    f5: Int = 5,
    f6: Int = 6,
    f7: Int = 7,
    f8: Int = 8,
    f9: Int = 9,
    f10: Int = 10,
    f11: Int = 11,
    f12: Int = 12,
    f13: Int = 13,
    f14: Option[String] = None
) derives JsonRW

case class Box[A](value: A, fallback: Option[A] = None) derives JsonRW

case class Tree(value: Int, children: List[Tree] = Nil) derives JsonRW

@discriminator("kind")
sealed trait Event derives JsonRW
object Event {
  case class Created(@aliases("title") name: String) extends Event
  @aliases("Removed") case class Deleted(id: Int) extends Event
  case object Stopped extends Event
  @fallback case class Unknown(kind: String) extends Event
}

enum Shape derives JsonRW {
  case Circle(radius: Double)
  case Square(side: Double)
}

enum Color derives JsonRW {
  case Red, Green
}

case class Address(city: String, zip: String = "71000") derives JsonRW
case class Person(
    name: String,
    @flatten address: Address,
    version: "v1" = "v1",
    id: Int | String = 0,
    @other rest: Map[String, Json] = Map.empty
) derives JsonRW

case class Update(name: Patch[String] = Patch.Keep, age: Patch[Option[Int]] = Patch.Keep) derives JsonRW

case class Email(value: String)
object Email {
  given JsonRW[Email] = JsonRW[String]
    .emap(s => if s.contains('@') then Right(Email(s)) else Left(s"not an email: $s"))(_.value)
    .withName("Email")
}

case class Celsius(degrees: Double)
object Celsius {
  given JsonRW[Celsius] = JsonRW[Double].bimap(Celsius(_))(_.degrees)
}

case class Contact(email: Email, temp: Celsius) derives JsonRW

/** One scenario: `run` returns what the release computed, `expected` what it must be. */
final class Check(val name: String, val expected: Any, val run: () => Any)

object Checks {
  private val id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")
  private val order =
    Order(id, LocalDate.of(2024, 1, 2), List(Item("a"), Item("b", 2, Some("x"))), Set("t"), Map("k" -> 1))
  private val orderJson =
    """{"id":"123e4567-e89b-12d3-a456-426614174000","date":"2024-01-02",""" +
      """"items":[{"name":"a","qty":1,"note":null},{"name":"b","qty":2,"note":"x"}],""" +
      """"tags":["t"],"meta":{"k":1},"nested":null}"""

  private def errors(json: String, parse: String => Any): List[String] =
    try {
      parse(json)
      Nil
    } catch { case e: ParsingException => e.errors.map(_.text).toList }

  val all: List[Check] = List(
    Check("product: write", orderJson, () => order.toJson()),
    Check("product: read", order, () => orderJson.parseJson[Order]),
    Check(
      "product: missing fields use defaults",
      Order(id, LocalDate.of(2024, 1, 2), List(Item("a"))),
      () =>
        """{"id":"123e4567-e89b-12d3-a456-426614174000","date":"2024-01-02","items":[{"name":"a"}]}""".parseJson[Order]
    ),
    Check(
      "product: write options",
      "{\n  \"name\": \"a\",\n  \"qty\": 1\n}",
      () => Item("a").toJson(spaces = 2, sort = true, dropNone = true)
    ),
    Check(
      "product: aggregated errors with paths",
      List("$.items[0].qty: expected Int, got \"x\"", "$.date: missing"),
      () =>
        errors("""{"id":"123e4567-e89b-12d3-a456-426614174000","items":[{"name":"a","qty":"x"}]}""", _.parseJson[Order])
    ),
    Check(
      "wide product: read and write",
      """{"f1":1,"f2":2,"f3":3,"f4":4,"f5":5,"f6":6,"f7":7,"f8":8,"f9":9,"f10":10,"f11":11,"f12":12,"f13":42,"f14":null}""",
      () => """{"f13":42}""".parseJson[Wide].toJson()
    ),
    Check("generic product", Box(1, Some(2)), () => """{"value":1,"fallback":2}""".parseJson[Box[Int]]),
    Check(
      "recursive product",
      """{"value":1,"children":[{"value":2,"children":[]}]}""",
      () => Tree(1, List(Tree(2))).toJson()
    ),
    Check("sum: write", """{"kind":"Created","name":"x"}""", () => (Event.Created("x"): Event).toJson()),
    Check("sum: read case object", Event.Stopped, () => """{"kind":"Stopped"}""".parseJson[Event]),
    Check(
      "sum: read aliases",
      List(Event.Created("t"), Event.Deleted(3)),
      () =>
        List("""{"kind":"Created","title":"t"}""".parseJson[Event], """{"kind":"Removed","id":3}""".parseJson[Event])
    ),
    Check("sum: fallback", Event.Unknown("Other"), () => """{"kind":"Other","x":1}""".parseJson[Event]),
    Check("enum ADT", Shape.Square(2.0), () => """{"@type":"Square","side":2.0}""".parseJson[Shape]),
    Check("simple enum", """["Red","Green"]""", () => List(Color.Red, Color.Green).toJson()),
    Check(
      "flatten, literal, union and @other: read",
      Person("ada", Address("Mostar"), "v1", "a1", Map("extra" -> Json.Bool(true))),
      () => """{"name":"ada","city":"Mostar","id":"a1","extra":true}""".parseJson[Person]
    ),
    Check(
      "flatten, literal, union and @other: write",
      """{"name":"ada","city":"Mostar","zip":"71000","version":"v1","id":7,"extra":true}""",
      () => Person("ada", Address("Mostar"), "v1", 7, Map("extra" -> Json.Bool(true))).toJson()
    ),
    Check(
      "literal mismatch",
      List("$.version: expected \"v1\", got \"v2\""),
      () => errors("""{"name":"a","city":"c","version":"v2"}""", _.parseJson[Person])
    ),
    Check("named tuple", """{"name":"ada","age":36}""", () => (name = "ada", age = 36).toJson()),
    Check(
      "patch: read",
      Update(Patch.Set("x"), Patch.Set(None)),
      () => """{"name":"x","age":null}""".parseJson[Update]
    ),
    Check("patch: write keeps out Keep", """{"age":3}""", () => Update(age = Patch.Set(Some(3))).toJson()),
    Check(
      "dynamic Json",
      Json.Obj(collection.immutable.VectorMap("a" -> Json.Arr(Vector(Json.Num("1"), Json.Null)))),
      () => """{"a":[1,null]}""".parseJson[Json]
    ),
    Check(
      "custom codecs: read",
      Contact(Email("a@b.c"), Celsius(21.5)),
      () => """{"email":"a@b.c","temp":21.5}""".parseJson[Contact]
    ),
    Check(
      "custom codecs: errors",
      List("$.email: not an email: x, got \"x\"", "$.temp: expected Double, got true"),
      () => errors("""{"email":"x","temp":true}""", _.parseJson[Contact])
    ),
    Check(
      "streams: write array and lines",
      List("""[{"name":"a","qty":1,"note":null}]""", "{\"name\":\"a\",\"qty\":1,\"note\":null}\n"),
      () => {
        val array = new ByteArrayOutputStream
        List(Item("a")).writeJsonArray(array)
        val lines = new ByteArrayOutputStream
        List(Item("a")).writeJsonLines(lines)
        List(array.toString(UTF_8), lines.toString(UTF_8))
      }
    ),
    Check(
      "streams: read array and lines",
      List(List(Item("a"), Item("b")), List(Item("c"))),
      () => {
        def in(s: String) = new ByteArrayInputStream(s.getBytes(UTF_8))
        List(
          in("""[{"name":"a"},{"name":"b"}]""").parseJsonArray[Item].toList,
          in("{\"name\":\"c\"}\n").parseJsonLines[Item].toList
        )
      }
    ),
    Check("bytes", Item("a"), () => """{"name":"a"}""".getBytes(UTF_8).parseJson[Item])
  )
}
