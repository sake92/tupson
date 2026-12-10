package comparison.libs

import zio.json.*
import comparison.*
import comparison.Check.*

/** The use cases with zio-json: annotations and codec mapping. */
object ZioJsonConfigured {
  case class Account(@jsonField("user_name") userName: String) derives JsonCodec
  @jsonMemberNames(SnakeCase) case class Person(firstName: String, homeTown: String) derives JsonCodec
  @jsonDiscriminator("kind") sealed trait Shape derives JsonCodec
  case class Circle(radius: Int) extends Shape
  enum Level derives JsonCodec { case Low; @jsonHint("very-high") case VeryHigh }
  case class Member(@jsonAliases("name") fullName: String) derives JsonCodec
  case class Profile(name: String, nick: Option[String]) derives JsonCodec
  @jsonNoExtraFields case class Named(name: String) derives JsonCodec
  case class ProfilePatch(nick: Option[Option[String]]) derives JsonCodec
  case class ItemId(value: Int)
  object ItemId { given JsonCodec[ItemId] = JsonCodec.int.transform(ItemId(_), _.value) }
  case class Item(id: ItemId) derives JsonCodec

  private def write[A: JsonEncoder](value: A): String = value.toJson
  private def read[A: JsonDecoder](json: String): A = json.fromJson[A].fold(e => throw Rejected(e), identity)

  val usages: Map[UseCase, Support] = Map(
    UseCase.RenameField -> Support.Yes("`@jsonField(\"user_name\")`", () => roundTrip(Account("Amira"))(write, read)),
    UseCase.SnakeCase -> Support.Yes(
      "`@jsonMemberNames(SnakeCase)`",
      () => roundTrip(Person("Amira", "Mostar"))(write, read)
    ),
    UseCase.DiscriminatorName -> Support.Yes(
      "`@jsonDiscriminator(\"kind\")`",
      () => roundTrip(Circle(1): Shape)(write, read)
    ),
    UseCase.RenameCase -> Support.Yes("`@jsonHint(\"very-high\")`", () => roundTrip(Level.VeryHigh)(write, read)),
    UseCase.OldFieldName -> Support.Yes(
      "`@jsonAliases(\"name\")`",
      () => reads("""{"fullName":"Amira"}""", """{"name":"Amira"}""")(read[Member])
    ),
    UseCase.DropNone -> Support.Yes("default", () => write(Profile("Amira", None))),
    UseCase.RejectUnknown -> Support.Yes(
      "`@jsonNoExtraFields`",
      () => reads("""{"name":"Amira","admin":true}""")(read[Named])
    ),
    UseCase.MissingVsNull -> Support.Yes(
      "`Option[Option[String]]`",
      () => reads("{}", """{"nick":null}""")(read[ProfilePatch])
    ),
    UseCase.ValueClass -> Support.Yes(
      "`JsonCodec.int.transform(...)`",
      () => roundTrip(Item(ItemId(7)))(write, read)
    )
  )
}
