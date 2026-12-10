package comparison.libs

import io.circe.{Codec, Decoder, Encoder, Printer}
import io.circe.derivation.{Configuration, ConfiguredCodec, ConfiguredEnumCodec, renaming}
import io.circe.parser.decode
import io.circe.syntax.*
import comparison.*
import comparison.Check.*

/** The use cases with circe: `ConfiguredCodec` with a `Configuration`, the printer, and codec mapping. */
object CirceConfigured {
  object rename {
    given Configuration = Configuration.default.withTransformMemberNames(renaming.replaceWith("userName" -> "user_name"))
    case class Account(userName: String) derives ConfiguredCodec
  }
  object snake {
    given Configuration = Configuration.default.withSnakeCaseMemberNames
    case class Person(firstName: String, homeTown: String) derives ConfiguredCodec
  }
  object tag {
    given Configuration = Configuration.default.withDiscriminator("kind")
    sealed trait Shape derives ConfiguredCodec
    case class Circle(radius: Int) extends Shape
  }
  object caseName {
    given Configuration = Configuration.default.withTransformConstructorNames(renaming.replaceWith("VeryHigh" -> "very-high"))
    enum Level derives ConfiguredEnumCodec { case Low, VeryHigh }
  }
  object strict {
    given Configuration = Configuration.default.withStrictDecoding
    case class Named(name: String) derives ConfiguredCodec
  }
  case class Profile(name: String, nick: Option[String]) derives Codec.AsObject
  case class ProfilePatch(nick: Option[Option[String]]) derives Codec.AsObject
  case class ItemId(value: Int)
  object ItemId { given Codec[ItemId] = Codec.from(Decoder[Int].map(ItemId(_)), Encoder[Int].contramap(_.value)) }
  case class Item(id: ItemId) derives Codec.AsObject

  private def write[A: Encoder](value: A): String = value.asJson.noSpaces
  private def read[A: Decoder](json: String): A = decode[A](json).fold(throw _, identity)

  val usages: Map[UseCase, Support] = Map(
    UseCase.RenameField -> Support.Yes(
      "`withTransformMemberNames(renaming.replaceWith(...))`",
      () => roundTrip(rename.Account("Amira"))(write, read)
    ),
    UseCase.SnakeCase -> Support.Yes(
      "`withSnakeCaseMemberNames`",
      () => roundTrip(snake.Person("Amira", "Mostar"))(write, read)
    ),
    UseCase.DiscriminatorName -> Support.Yes(
      "`withDiscriminator(\"kind\")`",
      () => roundTrip(tag.Circle(1): tag.Shape)(write, read)
    ),
    UseCase.RenameCase -> Support.Yes(
      "`withTransformConstructorNames(...)`",
      () => roundTrip(caseName.Level.VeryHigh)(write, read)
    ),
    UseCase.DropNone -> Support.Yes(
      "`Printer.noSpaces.copy(dropNullValues = true)`",
      () => Printer.noSpaces.copy(dropNullValues = true).print(Profile("Amira", None).asJson)
    ),
    UseCase.RejectUnknown -> Support.Yes(
      "`withStrictDecoding`",
      () => reads("""{"name":"Amira","admin":true}""")(read[strict.Named])
    ),
    UseCase.MissingVsNull -> Support.Yes(
      "`Option[Option[String]]`",
      () => reads("{}", """{"nick":null}""")(read[ProfilePatch])
    ),
    UseCase.ValueClass -> Support.Yes(
      "`Codec.from(Decoder[Int].map(...), Encoder[Int].contramap(...))`",
      () => roundTrip(Item(ItemId(7)))(write, read)
    )
  )
}
