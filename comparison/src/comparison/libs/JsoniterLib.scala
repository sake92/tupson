package comparison.libs

import java.time.{Instant, LocalDate}
import java.util.UUID
import com.github.plokhotnyuk.jsoniter_scala.core.*
import com.github.plokhotnyuk.jsoniter_scala.macros.JsonCodecMaker
import comparison.*

object JsoniterLib extends Lib("jsoniter-scala", "`JsonCodecMaker.make`") {
  type Codec[A] = JsonValueCodec[A]

  def read[A](json: String, codec: JsonValueCodec[A]): A = readFromString(json)(using codec)
  def write[A](value: A, codec: JsonValueCodec[A]): String = writeToString(value)(using codec)
  def isRejection(error: Throwable): Boolean = error.isInstanceOf[JsonReaderException]

  val int = Some(JsonCodecMaker.make[Int])
  val long = Some(JsonCodecMaker.make[Long])
  val string = Some(JsonCodecMaker.make[String])
  val ints = Some(JsonCodecMaker.make[List[Int]])
  val intMap = Some(JsonCodecMaker.make[Map[String, Int]])
  val uuid = Some(JsonCodecMaker.make[UUID])
  val instant = Some(JsonCodecMaker.make[Instant])
  val localDate = Some(JsonCodecMaker.make[LocalDate])
  val user = Some(JsonCodecMaker.make[User])
  val users = Some(JsonCodecMaker.make[List[User]])
  val profile = Some(JsonCodecMaker.make[Profile])
  val settings = Some(JsonCodecMaker.make[Settings])
  val server = Some(JsonCodecMaker.make[Server])
  val team = Some(JsonCodecMaker.make[Team])
  val event = Some(JsonCodecMaker.make[Event])
  val amounts = Some(JsonCodecMaker.make[Amounts])
  val color = Some(JsonCodecMaker.make[Color])
  val pet = Some(JsonCodecMaker.make[Pet])
  def configured = JsoniterConfigured.usages
}
