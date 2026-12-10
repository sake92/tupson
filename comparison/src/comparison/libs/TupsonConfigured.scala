package comparison.libs

import ba.sake.tupson.{*, given}
import comparison.*
import comparison.Check.*

/** The use cases with Tupson: annotations, write options and codec mapping. */
object TupsonConfigured {
  case class Account(`user_name`: String) derives JsonRW
  @discriminator("kind") sealed trait Shape derives JsonRW
  case class Circle(radius: Int) extends Shape
  enum Level derives JsonRW { case Low, `very-high` }
  case class Member(@aliases("name") fullName: String) derives JsonRW
  enum Size derives JsonRW { case Small; @aliases("Big") case Large }
  enum Status derives JsonRW { case Active; @fallback case Unknown }
  case class Profile(name: String, nick: Option[String]) derives JsonRW
  case class Address(city: String) derives JsonRW
  case class Order(id: Int, @flatten address: Address) derives JsonRW
  case class Doc(id: Int, @other rest: Map[String, Json]) derives JsonRW
  case class ProfilePatch(nick: Patch[Option[String]]) derives JsonRW
  case class ItemId(value: Int)
  object ItemId { given JsonRW[ItemId] = JsonRW[Int].bimap(ItemId(_))(_.value) }
  case class Item(id: ItemId) derives JsonRW

  private def write[A: JsonRW](value: A): String = value.toJson()
  private def read[A: JsonRW](json: String): A = json.parseJson[A]

  val usages: Map[UseCase, Support] = Map(
    UseCase.RenameField -> Support.Yes(
      "name the field `` `user_name` ``",
      () => roundTrip(Account("Amira"))(write, read)
    ),
    UseCase.SnakeCase -> Support.No("by design: name the fields that way"),
    UseCase.DiscriminatorName -> Support.Yes(
      "`@discriminator(\"kind\")`",
      () => roundTrip(Circle(1): Shape)(write, read)
    ),
    UseCase.RenameCase -> Support.Yes(
      "name the case `` `very-high` ``",
      () => roundTrip(Level.`very-high`)(write, read)
    ),
    UseCase.OldFieldName -> Support.Yes(
      "`@aliases(\"name\")`",
      () => reads("""{"fullName":"Amira"}""", """{"name":"Amira"}""")(read[Member])
    ),
    UseCase.OldCaseName -> Support.Yes(
      "`@aliases(\"Big\")`",
      () => renamed(Size.Large, "Large", "Big")(write, read)
    ),
    UseCase.Fallback -> Support.Yes(
      "`@fallback`",
      () => renamed(Status.Active, "Active", "Gone")(write, read)
    ),
    UseCase.DropNone -> Support.Yes(
      "`toJson(dropNone = true)`",
      () => Profile("Amira", None).toJson(dropNone = true)
    ),
    UseCase.RejectUnknown -> Support.No("by design"),
    UseCase.Flatten -> Support.Yes(
      "`@flatten`",
      () => roundTrip(Order(1, Address("Mostar")))(write, read)
    ),
    UseCase.KeepUnknown -> Support.Yes(
      "`@other rest: Map[String, Json]`",
      () => rewrite("""{"id":1,"extra":true}""")(write[Doc], read[Doc])
    ),
    UseCase.MissingVsNull -> Support.Yes(
      "`Patch[Option[String]]`",
      () => reads("{}", """{"nick":null}""")(read[ProfilePatch])
    ),
    UseCase.ValueClass -> Support.Yes(
      "`JsonRW[Int].bimap(ItemId(_))(_.value)`",
      () => roundTrip(Item(ItemId(7)))(write, read)
    )
  )
}
