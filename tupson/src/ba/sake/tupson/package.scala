package ba.sake.tupson

import java.io.{InputStream, OutputStream}
import scala.annotation.StaticAnnotation

extension (json: String) def parseJson[A](using rw: JsonRW[A]): A = rw.readJson(json)

extension (json: Array[Byte]) def parseJson[A](using rw: JsonRW[A]): A = rw.readJson(json)

extension (in: InputStream)
  /** Parses one UTF-8 JSON document and leaves the stream open. */
  def parseJson[A](using rw: JsonRW[A]): A = rw.readJson(in)

  /** Lazily parses the elements of a top-level JSON array, one per `next()`. */
  def parseJsonArray[A](using rw: JsonRW[A]): JsonStream[A] = new JsonStream(in, rw, array = true)

  /** Lazily parses newline-delimited JSON (NDJSON). Any whitespace may separate the values. */
  def parseJsonLines[A](using rw: JsonRW[A]): JsonStream[A] = new JsonStream(in, rw, array = false)

extension [A](value: A)
  def toJson(spaces: Int = 0, sort: Boolean = false)(using rw: JsonRW[A]): String =
    rw.renderJson(value, spaces, sort)

  /** Writes UTF-8 JSON and flushes the stream, leaving it open. */
  def writeJson(out: OutputStream, spaces: Int = 0, sort: Boolean = false)(using rw: JsonRW[A]): Unit =
    rw.writeTo(value, out, spaces, sort)

extension [A](values: IterableOnce[A])
  /** Writes the values as one JSON array, encoding one value at a time, then flushes the stream, leaving it open. */
  def writeJsonArray(out: OutputStream, spaces: Int = 0, sort: Boolean = false)(using rw: JsonRW[A]): Unit =
    TupsonWriter.writeArrayStream(values, out, spaces, sort, rw)

  /** Writes newline-delimited JSON (NDJSON), one value per line, then flushes the stream, leaving it open. */
  def writeJsonLines(out: OutputStream, sort: Boolean = false)(using rw: JsonRW[A]): Unit =
    TupsonWriter.writeLines(values, out, sort, rw)

/* exceptions */
sealed class TupsonException private[tupson] (msg: String, cause: Throwable = null) extends Exception(msg, cause)

private[tupson] final class DuplicateKeyException(path: String) extends TupsonException(s"$path: duplicate key")

final class ParsingException private[tupson] (val errors: Seq[ParseError])
    extends TupsonException(errors.map(_.text).mkString("; "))

/** One problem in a parsed document: where (`path`, like `$.items[2].name`), what (`msg`, like `expected Int, got
  * "30"`), and the JSON value found there, if any.
  */
case class ParseError(
    path: String,
    msg: String,
    value: Option[Any] = None
) {
  def text: String = s"$path: $msg"
}

/* annotations */
case class discriminator(name: String) extends StaticAnnotation

/** The JSON name of a sum type case or simple enum case: written instead of its Scala name. `aliases` are also accepted
  * when parsing, e.g. names the case had before a rename. All must be string literals.
  */
final case class named(name: String, aliases: Seq[String] = Nil) extends StaticAnnotation

/** Inlines a nested case class's derived fields into the containing JSON object. */
final class flatten extends StaticAnnotation

/** Captures unclaimed keys in a Map[String, Json] and writes them back as sibling fields. */
final class other extends StaticAnnotation
