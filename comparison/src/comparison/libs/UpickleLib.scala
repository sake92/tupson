package comparison.libs

import java.time.{Instant, LocalDate}
import java.util.UUID
import upickle.default.{ReadWriter, macroRW}
import comparison.*

object UpickleLib extends Lib("upickle", "`derives ReadWriter` (`macroRW` per case for sealed traits)") {
  type Codec[A] = ReadWriter[A]

  // upickle reports the failing path in a TraceException and the reason in its cause.
  def read[A](json: String, codec: ReadWriter[A]): A =
    try upickle.default.read[A](json)(using codec)
    catch {
      case e: upickle.core.TraceVisitor.TraceException =>
        throw Rejected(s"${e.getMessage}: ${Option(e.getCause).map(c => c.getMessage).getOrElse("")}")
    }
  def write[A](value: A, codec: ReadWriter[A]): String = upickle.default.write(value)(using codec)
  def isRejection(error: Throwable): Boolean = error match {
    case _: Rejected | _: upickle.core.AbortException | _: upickle.core.Abort | _: ujson.ParseException |
        _: ujson.IncompleteParseException =>
      true
    case _ => false
  }

  private given ReadWriter[User] = ReadWriter.derived
  private given ReadWriter[Profile] = ReadWriter.derived
  private given ReadWriter[Settings] = ReadWriter.derived
  private given ReadWriter[Server] = ReadWriter.derived
  private given ReadWriter[Team] = ReadWriter.derived
  private given ReadWriter[Amounts] = ReadWriter.derived
  private given ReadWriter[Color] = ReadWriter.derived
  // ReadWriter.derived for a sealed trait, next to any other derived codec, crashes the compiler (Scala 3.7 to 3.9,
  // upickle 4.4.3: ClassCastException, NoSymbol.asClass in Typer.typedTypeOrClassDef). macroRW with a codec per case,
  // upickle's other documented style, works.
  private given ReadWriter[Cat] = macroRW
  private given ReadWriter[Dog] = macroRW
  private given ReadWriter[Fish.type] = macroRW
  private given ReadWriter[Pet] = macroRW

  val int = Some(summon[ReadWriter[Int]])
  val long = Some(summon[ReadWriter[Long]])
  val string = Some(summon[ReadWriter[String]])
  val ints = Some(summon[ReadWriter[List[Int]]])
  val intMap = Some(summon[ReadWriter[Map[String, Int]]])
  val uuid = Some(summon[ReadWriter[UUID]])
  // upickle has no java.time instances.
  val instant = None
  val localDate = None
  val user = Some(summon[ReadWriter[User]])
  val users = Some(summon[ReadWriter[List[User]]])
  val profile = Some(summon[ReadWriter[Profile]])
  val settings = Some(summon[ReadWriter[Settings]])
  val server = Some(summon[ReadWriter[Server]])
  val team = Some(summon[ReadWriter[Team]])
  val event = None
  val amounts = Some(summon[ReadWriter[Amounts]])
  val color = Some(summon[ReadWriter[Color]])
  val pet = Some(summon[ReadWriter[Pet]])
  def configured = UpickleConfigured.usages
}
