package comparison.libs

import com.github.plokhotnyuk.jsoniter_scala.core.*
import com.github.plokhotnyuk.jsoniter_scala.macros.{CodecMakerConfig, JsonCodecMaker, named}
import comparison.*
import comparison.Check.*

/** The use cases with jsoniter-scala: `@named` and `CodecMakerConfig`. */
object JsoniterConfigured {
  case class Account(@named("user_name") userName: String)
  case class Person(firstName: String, homeTown: String)
  sealed trait Shape
  case class Circle(radius: Int) extends Shape
  enum Level { case Low; @named("very-high") case VeryHigh }
  case class Profile(name: String, nick: Option[String])
  case class Named(name: String)
  case class ProfilePatch(nick: Option[Option[String]])
  case class ItemId(value: Int) extends AnyVal
  case class Item(id: ItemId)

  private def write[A](codec: JsonValueCodec[A])(value: A): String = writeToString(value)(using codec)
  private def read[A](codec: JsonValueCodec[A])(json: String): A = readFromString(json)(using codec)

  private val account = JsonCodecMaker.make[Account]
  private val person = JsonCodecMaker.make[Person](CodecMakerConfig.withFieldNameMapper(JsonCodecMaker.enforce_snake_case))
  private val shape = JsonCodecMaker.make[Shape](CodecMakerConfig.withDiscriminatorFieldName(Some("kind")))
  private val level = JsonCodecMaker.make[Level]
  private val profile = JsonCodecMaker.make[Profile]
  private val named_ = JsonCodecMaker.make[Named](CodecMakerConfig.withSkipUnexpectedFields(false))
  private val patch = JsonCodecMaker.make[ProfilePatch](CodecMakerConfig.withSkipNestedOptionValues(true))
  private val item = JsonCodecMaker.make[Item]

  val usages: Map[UseCase, Support] = Map(
    UseCase.RenameField -> Support.Yes(
      "`@named(\"user_name\")`",
      () => roundTrip(Account("Amira"))(write(account), read(account))
    ),
    UseCase.SnakeCase -> Support.Yes(
      "`withFieldNameMapper(enforce_snake_case)`",
      () => roundTrip(Person("Amira", "Mostar"))(write(person), read(person))
    ),
    UseCase.DiscriminatorName -> Support.Yes(
      "`withDiscriminatorFieldName(Some(\"kind\"))`",
      () => roundTrip(Circle(1): Shape)(write(shape), read(shape))
    ),
    UseCase.RenameCase -> Support.Yes(
      "`@named(\"very-high\")`",
      () => roundTrip(Level.VeryHigh)(write(level), read(level))
    ),
    UseCase.DropNone -> Support.Yes("default", () => write(profile)(Profile("Amira", None))),
    UseCase.RejectUnknown -> Support.Yes(
      "`withSkipUnexpectedFields(false)`",
      () => reads("""{"name":"Amira","admin":true}""")(read(named_))
    ),
    UseCase.MissingVsNull -> Support.Yes(
      "`Option[Option[String]]` + `withSkipNestedOptionValues(true)`",
      () => reads("{}", """{"nick":null}""")(read(patch))
    ),
    UseCase.ValueClass -> Support.Yes(
      "default for `extends AnyVal`",
      () => roundTrip(Item(ItemId(7)))(write(item), read(item))
    )
  )
}
