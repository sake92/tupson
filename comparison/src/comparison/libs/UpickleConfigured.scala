package comparison.libs

import upickle.default.{ReadWriter, macroRW, readwriter}
import upickle.implicits.{allowUnknownKeys, flatten, key}
import comparison.*
import comparison.Check.*

/** The use cases with upickle: `@key`, `@flatten`, `@allowUnknownKeys`, a custom API object and codec mapping. */
object UpickleConfigured {
  /** upickle's documented way to rename every key: an API object that maps them. */
  object SnakePickle extends upickle.AttributeTagged {
    private def toSnake(s: String) = s.replaceAll("([A-Z])", "_$1").toLowerCase
    private def toCamel(s: String) = {
      val parts = s.split("_")
      parts.head + parts.tail.map(_.capitalize).mkString
    }
    override def objectAttributeKeyReadMap(s: CharSequence): CharSequence = toCamel(s.toString)
    override def objectAttributeKeyWriteMap(s: CharSequence): CharSequence = toSnake(s.toString)
  }

  case class Account(@key("user_name") userName: String) derives ReadWriter
  case class Person(firstName: String, homeTown: String) derives SnakePickle.ReadWriter
  @key("kind") sealed trait Shape
  case class Circle(radius: Int) extends Shape
  given ReadWriter[Circle] = macroRW
  given ReadWriter[Shape] = macroRW
  enum Level derives ReadWriter { case Low; @key("very-high") case VeryHigh }
  case class Profile(name: String, nick: Option[String] = None) derives ReadWriter
  @allowUnknownKeys(false) case class Named(name: String) derives ReadWriter
  case class Address(city: String) derives ReadWriter
  case class Order(id: Int, @flatten address: Address) derives ReadWriter
  case class Doc(id: Int, @flatten rest: Map[String, ujson.Value]) derives ReadWriter
  case class ProfilePatch(nick: Option[Option[String]]) derives ReadWriter
  case class ItemId(value: Int)
  object ItemId { given ReadWriter[ItemId] = readwriter[Int].bimap[ItemId](_.value, ItemId(_)) }
  case class Item(id: ItemId) derives ReadWriter

  private def write[A: ReadWriter](value: A): String = upickle.default.write(value)
  private def read[A: ReadWriter](json: String): A = upickle.default.read[A](json)

  val usages: Map[UseCase, Support] = Map(
    UseCase.RenameField -> Support.Yes("`@key(\"user_name\")`", () => roundTrip(Account("Amira"))(write, read)),
    UseCase.SnakeCase -> Support.Yes(
      "custom `AttributeTagged` API object",
      () => roundTrip(Person("Amira", "Mostar"))(SnakePickle.write(_), SnakePickle.read[Person](_))
    ),
    UseCase.DiscriminatorName -> Support.Yes(
      "`@key(\"kind\")` on the sealed trait",
      () => roundTrip[Shape](Circle(1))(write[Shape], read[Shape])
    ),
    UseCase.RenameCase -> Support.Yes("`@key(\"very-high\")`", () => roundTrip(Level.VeryHigh)(write, read)),
    UseCase.DropNone -> Support.Yes("default `= None` on the field", () => write(Profile("Amira", None))),
    UseCase.RejectUnknown -> Support.Yes(
      "`@allowUnknownKeys(false)`",
      () => reads("""{"name":"Amira","admin":true}""")(read[Named])
    ),
    UseCase.Flatten -> Support.Yes("`@flatten`", () => roundTrip(Order(1, Address("Mostar")))(write, read)),
    UseCase.KeepUnknown -> Support.Yes(
      "`@flatten rest: Map[String, ujson.Value]`",
      () => rewrite("""{"id":1,"extra":true}""")(write[Doc], read[Doc])
    ),
    UseCase.MissingVsNull -> Support.Yes(
      "`Option[Option[String]]`",
      () => reads("{}", """{"nick":null}""")(read[ProfilePatch])
    ),
    UseCase.ValueClass -> Support.Yes(
      "`readwriter[Int].bimap(...)`",
      () => roundTrip(Item(ItemId(7)))(write, read)
    )
  )
}
