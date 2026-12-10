package comparison.libs

import java.time.{Instant, LocalDate}
import java.util.UUID
import ba.sake.tupson.{JsonRW, TupsonException, parseJson, toJson}
import comparison.*

object TupsonLib extends Lib("Tupson", "`derives JsonRW`") {
  type Codec[A] = JsonRW[A]

  def read[A](json: String, codec: JsonRW[A]): A = json.parseJson[A](using codec)
  def write[A](value: A, codec: JsonRW[A]): String = value.toJson()(using codec)
  def isRejection(error: Throwable): Boolean = error.isInstanceOf[TupsonException]

  private given JsonRW[User] = JsonRW.derived
  private given JsonRW[Profile] = JsonRW.derived
  private given JsonRW[Settings] = JsonRW.derived
  private given JsonRW[Server] = JsonRW.derived
  private given JsonRW[Team] = JsonRW.derived
  private given JsonRW[Event] = JsonRW.derived
  private given JsonRW[Amounts] = JsonRW.derived
  private given JsonRW[Color] = JsonRW.derived
  private given JsonRW[Pet] = JsonRW.derived

  val int = Some(JsonRW[Int])
  val long = Some(JsonRW[Long])
  val string = Some(JsonRW[String])
  val ints = Some(JsonRW[List[Int]])
  val intMap = Some(JsonRW[Map[String, Int]])
  val uuid = Some(JsonRW[UUID])
  val instant = Some(JsonRW[Instant])
  val localDate = Some(JsonRW[LocalDate])
  val user = Some(JsonRW[User])
  val users = Some(JsonRW[List[User]])
  val profile = Some(JsonRW[Profile])
  val settings = Some(JsonRW[Settings])
  val server = Some(JsonRW[Server])
  val team = Some(JsonRW[Team])
  val event = Some(JsonRW[Event])
  val amounts = Some(JsonRW[Amounts])
  val color = Some(JsonRW[Color])
  val pet = Some(JsonRW[Pet])
  def configured = TupsonConfigured.usages
}
