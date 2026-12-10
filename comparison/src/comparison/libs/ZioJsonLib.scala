package comparison.libs

import java.time.{Instant, LocalDate}
import java.util.UUID
import zio.json.*
import comparison.*

object ZioJsonLib extends Lib("zio-json", "`derives JsonCodec`") {
  type Codec[A] = JsonCodec[A]

  def read[A](json: String, codec: JsonCodec[A]): A =
    codec.decoder.decodeJson(json).fold(error => throw Rejected(error), identity)
  def write[A](value: A, codec: JsonCodec[A]): String = codec.encoder.encodeJson(value, None).toString
  def isRejection(error: Throwable): Boolean = error.isInstanceOf[Rejected]

  private def codec[A](using encoder: JsonEncoder[A], decoder: JsonDecoder[A]): Option[JsonCodec[A]] =
    Some(JsonCodec(encoder, decoder))

  private given JsonCodec[User] = DeriveJsonCodec.gen
  private given JsonCodec[Profile] = DeriveJsonCodec.gen
  private given JsonCodec[Settings] = DeriveJsonCodec.gen
  private given JsonCodec[Server] = DeriveJsonCodec.gen
  private given JsonCodec[Team] = DeriveJsonCodec.gen
  private given JsonCodec[Event] = DeriveJsonCodec.gen
  private given JsonCodec[Amounts] = DeriveJsonCodec.gen
  private given JsonCodec[Color] = DeriveJsonCodec.gen
  private given JsonCodec[Pet] = DeriveJsonCodec.gen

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
  def configured = ZioJsonConfigured.usages
}
