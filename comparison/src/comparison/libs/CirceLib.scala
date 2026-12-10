package comparison.libs

import java.time.{Instant, LocalDate}
import java.util.UUID
import io.circe.{Codec as CirceCodec, Decoder, Encoder}
import comparison.*

object CirceLib extends Lib("circe", "`derives Codec.AsObject`") {
  type Codec[A] = CirceCodec[A]

  def read[A](json: String, codec: CirceCodec[A]): A =
    io.circe.parser.decode[A](json)(using codec).fold(error => throw Rejected(error.getMessage), identity)
  def write[A](value: A, codec: CirceCodec[A]): String = codec(value).noSpaces
  def isRejection(error: Throwable): Boolean = error.isInstanceOf[Rejected]

  private def codec[A](using decoder: Decoder[A], encoder: Encoder[A]): Option[CirceCodec[A]] =
    Some(CirceCodec.from(decoder, encoder))

  // Scala 3 derivation in circe-core (`derives Codec`).
  private given CirceCodec[User] = CirceCodec.AsObject.derived
  private given CirceCodec[Profile] = CirceCodec.AsObject.derived
  private given CirceCodec[Settings] = CirceCodec.AsObject.derived
  private given CirceCodec[Server] = CirceCodec.AsObject.derived
  private given CirceCodec[Team] = CirceCodec.AsObject.derived
  private given CirceCodec[Event] = CirceCodec.AsObject.derived
  private given CirceCodec[Amounts] = CirceCodec.AsObject.derived
  private given CirceCodec[Color] = CirceCodec.AsObject.derived
  private given CirceCodec[Pet] = CirceCodec.AsObject.derived

  val int = codec[Int]
  val long = codec[Long]
  val string = codec[String]
  val ints = codec[List[Int]]
  val intMap = codec[Map[String, Int]]
  val uuid = codec[UUID]
  val instant = codec[Instant]
  val localDate = codec[LocalDate]
  val user = codec[User]
  val users = codec[List[User]]
  val profile = codec[Profile]
  val settings = codec[Settings]
  val server = codec[Server]
  val team = codec[Team]
  val event = codec[Event]
  val amounts = codec[Amounts]
  val color = codec[Color]
  val pet = codec[Pet]
  def configured = CirceConfigured.usages
}
