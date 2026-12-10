package comparison.libs

import java.time.{Instant, LocalDate}
import java.util.UUID
import play.api.libs.json.*
import comparison.*

object PlayJsonLib extends Lib("play-json", "`Json.format` per type") {
  type Codec[A] = Format[A]

  def read[A](json: String, codec: Format[A]): A =
    Json.parse(json).validate[A](using codec) match {
      case JsSuccess(value, _) => value
      case JsError(errors)     =>
        throw Rejected(
          errors.map((path, problems) => s"$path: ${problems.flatMap(_.messages).mkString(", ")}").mkString("; ")
        )
    }
  def write[A](value: A, codec: Format[A]): String = Json.stringify(codec.writes(value))
  def isRejection(error: Throwable): Boolean =
    error.isInstanceOf[Rejected] || error.getClass.getName.startsWith("com.fasterxml.jackson.")

  private def codec[A](using format: Format[A]): Option[Format[A]] = Some(format)

  private given Format[User] = Json.format
  private given Format[Profile] = Json.format
  private given Format[Settings] = Json.format
  private given Format[Server] = Json.format
  private given Format[Team] = Json.format
  private given Format[Event] = Json.format
  private given Format[Amounts] = Json.format
  private given Format[Cat] = Json.format
  private given Format[Dog] = Json.format
  private given Format[Fish.type] = Json.format
  private given Format[Pet] = Json.format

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
  // play-json derives no codec for Scala 3 enums.
  val color = None
  val pet = codec[Pet]
  def configured = PlayJsonConfigured.usages
}
