package comparison.libs

import play.api.libs.json.*
import comparison.*
import comparison.Check.*

/** The use cases with play-json: `JsonConfiguration` and `Json.valueFormat`. */
object PlayJsonConfigured {
  case class Account(userName: String)
  case class Person(firstName: String, homeTown: String)
  sealed trait Shape
  case class Circle(radius: Int) extends Shape
  case class Profile(name: String, nick: Option[String])
  case class ItemId(value: Int) extends AnyVal
  case class Item(id: ItemId)

  private val account: Format[Account] =
    Json.configured(using JsonConfiguration(JsonNaming { case "userName" => "user_name"; case n => n })).format[Account]
  private val person: Format[Person] = Json.configured(using JsonConfiguration(JsonNaming.SnakeCase)).format[Person]
  private given Format[Circle] = Json.format[Circle]
  private val shape: Format[Shape] = Json.configured(using JsonConfiguration(discriminator = "kind")).format[Shape]
  private val profile: Format[Profile] = Json.format[Profile]
  private given Format[ItemId] = Json.valueFormat[ItemId]
  private val item: Format[Item] = Json.format[Item]

  private def write[A](format: Format[A])(value: A): String = Json.stringify(format.writes(value))
  private def read[A](format: Format[A])(json: String): A = Json.parse(json).as[A](using format)

  val usages: Map[UseCase, Support] = Map(
    UseCase.RenameField -> Support.Yes(
      "`JsonConfiguration(JsonNaming { ... })`",
      () => roundTrip(Account("Amira"))(write(account), read(account))
    ),
    UseCase.SnakeCase -> Support.Yes(
      "`JsonConfiguration(JsonNaming.SnakeCase)`",
      () => roundTrip(Person("Amira", "Mostar"))(write(person), read(person))
    ),
    UseCase.DiscriminatorName -> Support.Yes(
      "`JsonConfiguration(discriminator = \"kind\")`",
      () => roundTrip(Circle(1): Shape)(write(shape), read(shape))
    ),
    UseCase.RenameCase -> Support.No("no derivation for Scala 3 enums"),
    UseCase.OldCaseName -> Support.No("no derivation for Scala 3 enums"),
    UseCase.Fallback -> Support.No("no derivation for Scala 3 enums"),
    UseCase.DropNone -> Support.Yes("default", () => write(profile)(Profile("Amira", None))),
    UseCase.MissingVsNull -> Support.No("no `Option[Option[_]]` codec"),
    UseCase.ValueClass -> Support.Yes("`Json.valueFormat[ItemId]`", () => roundTrip(Item(ItemId(7)))(write(item), read(item)))
  )
}
