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
  /** `sort` writes object keys in order; `dropNone` leaves out case class fields that are `None`, unless their default
    * is something else.
    */
  def toJson(spaces: Int = 0, sort: Boolean = false, dropNone: Boolean = false)(using rw: JsonRW[A]): String =
    rw.renderJson(value, spaces, sort, dropNone)

  /** Writes JSON as `options` say. */
  def toJson(options: WriteOptions)(using rw: JsonRW[A]): String =
    rw.renderJson(value, options.spaces, options.sort, options.dropNone)

  /** Writes UTF-8 JSON and flushes the stream, leaving it open. */
  def writeJson(out: OutputStream, spaces: Int = 0, sort: Boolean = false, dropNone: Boolean = false)(using
      rw: JsonRW[A]
  ): Unit =
    rw.writeTo(value, out, spaces, sort, dropNone)

  /** Writes UTF-8 JSON as `options` say and flushes the stream, leaving it open. */
  def writeJson(out: OutputStream, options: WriteOptions)(using rw: JsonRW[A]): Unit =
    rw.writeTo(value, out, options.spaces, options.sort, options.dropNone)

extension [A](values: IterableOnce[A])
  /** Writes the values as one JSON array, encoding one value at a time, then flushes the stream, leaving it open. */
  def writeJsonArray(out: OutputStream, spaces: Int = 0, sort: Boolean = false, dropNone: Boolean = false)(using
      rw: JsonRW[A]
  ): Unit =
    TupsonWriter.writeArrayStream(values, out, spaces, sort, dropNone, rw)

  /** Writes the values as one JSON array, as `options` say, encoding one value at a time, then flushes the stream,
    * leaving it open.
    */
  def writeJsonArray(out: OutputStream, options: WriteOptions)(using rw: JsonRW[A]): Unit =
    TupsonWriter.writeArrayStream(values, out, options.spaces, options.sort, options.dropNone, rw)

  /** Writes newline-delimited JSON (NDJSON), one value per line, then flushes the stream, leaving it open. */
  def writeJsonLines(out: OutputStream, sort: Boolean = false, dropNone: Boolean = false)(using rw: JsonRW[A]): Unit =
    TupsonWriter.writeLines(values, out, sort, dropNone, rw)

  /** Writes newline-delimited JSON (NDJSON) as `options` say, one value per line, then flushes the stream, leaving it
    * open. `options.spaces` is ignored: each value must stay on one line.
    */
  def writeJsonLines(out: OutputStream, options: WriteOptions)(using rw: JsonRW[A]): Unit =
    TupsonWriter.writeLines(values, out, options.sort, options.dropNone, rw)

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

/** Other names accepted when parsing a case class field, sum type case or enum case, e.g. the names it had before a
  * rename. Writing always uses the Scala name. All must be string literals.
  */
final case class aliases(names: String*) extends StaticAnnotation

/** Marks the case of a sum type or simple enum that parses values with an unknown discriminator or name, e.g. ones
  * added by a newer producer. At most one per sum type, nested sealed types included. A fallback case with a String
  * field named like the discriminator reads the tag into it, and writes it back.
  */
final class fallback extends StaticAnnotation

/** Inlines a nested case class's derived fields into the containing JSON object. */
final class flatten extends StaticAnnotation

/** Captures unclaimed keys in a Map[String, Json] and writes them back as sibling fields. */
final class other extends StaticAnnotation
