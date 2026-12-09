package ba.sake.tupson

import java.io.{InputStream, OutputStream}
import java.math.{BigDecimal, BigInteger, MathContext}
import java.net.URI
import java.time.{Duration, Instant, LocalDate, LocalDateTime, LocalTime, Period}
import java.time.{DayOfWeek, Month, MonthDay, Year, YearMonth}
import java.time.{OffsetDateTime, OffsetTime, ZoneId, ZoneOffset, ZonedDateTime}
import java.util.UUID
import scala.collection.mutable.HashSet
import scala.deriving.Mirror
import scala.util.control.NonFatal
import scala.NamedTuple.AnyNamedTuple
import scala.reflect.ClassTag
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.*
import TupsonWriter.{EncodeState, nested}

/** A JSON codec that reads and writes directly through the backend.
  *
  * Decoding reports up to ten validation errors per document. Syntax errors are fatal.
  */
abstract class JsonRW[A] private[tupson] () {
  private val reader = new TupsonReader(this)
  private val sortedWriter = new TupsonWriter(this, EncodeState(sort = true))
  private val unsortedWriter = new TupsonWriter(this, EncodeState(sort = false))

  /** Converts in both directions. An exception thrown by `read`, like a constructor's `require`, is reported as an
    * error at the value's path, with the exception's message ("requirement failed: ..., got 0"); use [[emap]] to choose
    * the message.
    */
  final def bimap[B](read: A => B)(write: B => A): JsonRW[B] =
    mapped(
      (value, ctx) =>
        try read(value)
        catch {
          case NonFatal(error) =>
            val reason = Option(error.getMessage).getOrElse(error.getClass.getSimpleName)
            ctx.fail(reason, Some(shown(value)))
            null.asInstanceOf[B]
        }, write
    )

  /** Converts in both directions; a `Left(message)` from `read` is reported as an error at the value's path. */
  final def emap[B](read: A => Either[String, B])(write: B => A): JsonRW[B] =
    mapped(
      (value, ctx) =>
        read(value) match {
          case Right(result) => result
          case Left(message) =>
            ctx.fail(message, Some(shown(value)))
            null.asInstanceOf[B]
        },
      write
    )

  /** This codec, naming `name` as the expected type when the JSON has the wrong type: "expected Email, got 42", instead
    * of the type it was mapped from. Works on any codec.
    */
  final def withName(name: String): JsonRW[A] = this match {
    case described: DescribedCodec[A @unchecked] => DescribedCodec(described.inner, name, described.exampleText)
    case _                                       => DescribedCodec(this, name, null)
  }

  /** This codec, showing `example` when the JSON has the wrong type: "expected Email like 'amira@example.com', got 42".
    * Give it as it appears inside the JSON, without quotes. Works on any codec.
    */
  final def withExample(example: String): JsonRW[A] = this match {
    case described: DescribedCodec[A @unchecked] => DescribedCodec(described.inner, described.name, example)
    case _                                       => DescribedCodec(this, null, example)
  }

  /** `value` as JSON, for error messages. */
  private def shown(value: A): String = renderJson(value, 0, sort = false).take(100)

  private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A
  private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit
  private[tupson] def default: Option[A] = None

  /** The JsonKinds this codec reads; anything else it rejects without consuming input. */
  private[tupson] def kinds: Int = JsonKinds.Any

  /** An example of the JSON this codec reads, without quotes, that errors show as the expected form; null if none. */
  private[tupson] def example: String = null
  private[tupson] def shouldWriteField(value: A): Boolean = true

  /** Whether `value` is an empty Option, which `dropNone` leaves out of case classes. */
  private[tupson] def isNone(value: A): Boolean = false

  private[tupson] def readJson(json: String): A = reader.read(json)
  private[tupson] def readJson(json: Array[Byte]): A = reader.read(json)
  private[tupson] def readJson(in: InputStream): A = reader.read(in)

  private[tupson] def renderJson(value: A, spaces: Int, sort: Boolean, dropNone: Boolean = false): String =
    writer(sort, dropNone).render(value, spaces)

  private[tupson] def writeTo(value: A, out: OutputStream, spaces: Int, sort: Boolean, dropNone: Boolean): Unit =
    writer(sort, dropNone).write(value, out, spaces)

  private def writer(sort: Boolean, dropNone: Boolean): TupsonWriter[A] =
    if dropNone then new TupsonWriter(this, EncodeState(sort, dropNone))
    else if sort then sortedWriter
    else unsortedWriter

  private def mapped[B](read: (A, DecodeContext) => B, write: B => A): JsonRW[B] =
    new JsonRW[B] {
      override private[tupson] def kinds: Int = JsonRW.this.kinds
      override private[tupson] def example: String = JsonRW.this.example

      private[tupson] def decode(in: JsonReader, ctx: DecodeContext): B =
        ctx.ifValid(JsonRW.this.decode(in, ctx))(read(_, ctx))(null.asInstanceOf[B])

      private[tupson] def encode(value: B, out: JsonWriter, state: EncodeState): Unit =
        JsonRW.this.encode(write(value), out, state)
    }
}

object JsonRW extends LowPriorityJsonRWInstances {
  def apply[A](using rw: JsonRW[A]): JsonRW[A] = rw

  inline def derived[A](using mirror: Mirror.Of[A]): JsonRW[A] =
    inline mirror match {
      case _: Mirror.ProductOf[A] => JsonRWProduct.derived[A]
      case sum: Mirror.SumOf[A]   => JsonRWSum.derived[A](sum)
    }

  inline given [A: IsUnion]: JsonRW[A] = JsonRWUnion.derived[A]

  given JsonRW[String] with {
    override private[tupson] def kinds: Int = JsonKinds.String

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): String =
      readToken(in, ctx, "String", null: String)(_ == '"')(in.readString(null))

    private[tupson] def encode(value: String, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Char] with {
    override private[tupson] def kinds: Int = JsonKinds.String

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Char =
      readToken(in, ctx, "Char", 0.toChar)(_ == '"') {
        val value = in.readString(null)
        if value.length == 1 then value.charAt(0)
        else {
          ctx.fail("expected one character", Some(value.toJson().take(100)))
          0.toChar
        }
      }

    private[tupson] def encode(value: Char, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Boolean] with {
    override private[tupson] def kinds: Int = JsonKinds.Boolean

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Boolean =
      readToken(in, ctx, "Boolean", false)(b => b == 't' || b == 'f')(in.readBoolean())

    private[tupson] def encode(value: Boolean, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Int] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Int =
      readNumber(in, ctx, "Int", 0)(in.readInt())

    private[tupson] def encode(value: Int, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Long] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Long =
      readNumber(in, ctx, "Long", 0L)(in.readLong())

    private[tupson] def encode(value: Long, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Float] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Float =
      readNumber(in, ctx, "Float", 0f, integral = false)(finiteFloat(in, in.readFloat()))

    private[tupson] def encode(value: Float, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value.toDouble)
  }

  given JsonRW[Double] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Double =
      readNumber(in, ctx, "Double", 0d, integral = false)(finiteDouble(in, in.readDouble()))

    private[tupson] def encode(value: Double, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  // jsoniter parses and writes these from and to bytes, without a String in between.
  given JsonRW[UUID] = parsedString("UUID", "123e4567-e89b-12d3-a456-426614174000")(_.readUUID(null))(_.writeVal(_))
  given JsonRW[URI] = stringValue("URI")(new URI(_))

  given JsonRW[Instant] = parsedString("Instant", "2024-01-02T03:04:05Z")(_.readInstant(null))(_.writeVal(_))
  given JsonRW[Duration] = parsedString("Duration", "PT1H30M")(_.readDuration(null))(_.writeVal(_))
  given JsonRW[Period] = parsedString("Period", "P1Y2M3D")(_.readPeriod(null))(_.writeVal(_))
  given JsonRW[LocalDate] = parsedString("LocalDate", "2024-01-02")(_.readLocalDate(null))(_.writeVal(_))
  given JsonRW[LocalTime] = parsedString("LocalTime", "03:04:05")(_.readLocalTime(null))(_.writeVal(_))
  given JsonRW[LocalDateTime] =
    parsedString("LocalDateTime", "2024-01-02T03:04:05")(_.readLocalDateTime(null))(_.writeVal(_))
  given JsonRW[OffsetDateTime] =
    parsedString("OffsetDateTime", "2024-01-02T03:04:05+01:00")(_.readOffsetDateTime(null))(_.writeVal(_))
  given JsonRW[OffsetTime] = parsedString("OffsetTime", "03:04:05+01:00")(_.readOffsetTime(null))(_.writeVal(_))
  given JsonRW[ZonedDateTime] =
    parsedString("ZonedDateTime", "2024-01-02T03:04:05+01:00[Europe/Paris]")(_.readZonedDateTime(null))(_.writeVal(_))
  given JsonRW[ZoneId] = parsedString("ZoneId", "Europe/Paris")(_.readZoneId(null))(_.writeVal(_))
  given JsonRW[ZoneOffset] = parsedString("ZoneOffset", "+01:00")(_.readZoneOffset(null))(_.writeVal(_))
  given JsonRW[YearMonth] = parsedString("YearMonth", "2024-01")(_.readYearMonth(null))(_.writeVal(_))
  given JsonRW[MonthDay] = parsedString("MonthDay", "--01-02")(_.readMonthDay(null))(_.writeVal(_))
  // jsoniter writes years outside 1000-9999 as "0000", "+10000": Java's form keeps values written before readable.
  given JsonRW[Year] = stringValue("Year", "2024")(Year.parse)
  given JsonRW[Month] = stringValue("Month", "JANUARY")(Month.valueOf)
  given JsonRW[DayOfWeek] = stringValue("DayOfWeek", "MONDAY")(DayOfWeek.valueOf)

  given JsonRW[BigDecimal] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): BigDecimal =
      readNumber(in, ctx, "BigDecimal", null: BigDecimal, integral = false)(readBigDecimal(in))

    private[tupson] def encode(value: BigDecimal, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(scala.math.BigDecimal(value))
  }

  given JsonRW[BigInteger] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): BigInteger =
      readNumber(in, ctx, "BigInteger", null: BigInteger)(in.readBigInt(null, JsonReader.bigIntDigitsLimit).bigInteger)

    private[tupson] def encode(value: BigInteger, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(BigInt(value))
  }

  given scalaBigDecimal: JsonRW[scala.math.BigDecimal] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): scala.math.BigDecimal =
      readNumber(in, ctx, "BigDecimal", null: scala.math.BigDecimal, integral = false) {
        in.readBigDecimal(
          null,
          MathContext.UNLIMITED,
          JsonReader.bigDecimalScaleLimit,
          JsonReader.bigDecimalDigitsLimit
        )
      }

    private[tupson] def encode(value: scala.math.BigDecimal, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given scalaBigInt: JsonRW[BigInt] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): BigInt =
      readNumber(in, ctx, "BigInt", null: BigInt)(in.readBigInt(null, JsonReader.bigIntDigitsLimit))

    private[tupson] def encode(value: BigInt, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Short] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Short =
      readNumber(in, ctx, "Short", 0.toShort)(in.readShort())

    private[tupson] def encode(value: Short, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given JsonRW[Byte] with {
    override private[tupson] def kinds: Int = JsonKinds.Number

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Byte =
      readNumber(in, ctx, "Byte", 0.toByte)(in.readByte())

    private[tupson] def encode(value: Byte, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(value)
  }

  given [A](using element: JsonRW[A]): JsonRW[Option[A]] with {
    override private[tupson] def kinds: Int = JsonKinds.Null | element.kinds

    override private[tupson] def default: Option[Option[A]] = Some(None)

    override private[tupson] def isNone(value: Option[A]): Boolean = value.isEmpty

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Option[A] = {
      if in.isNextToken('n') then in.readNullOrError(None, "expected null")
      else {
        in.rollbackToken()
        ctx.ifValid(element.decode(in, ctx))(Option(_))(None)
      }
    }

    private[tupson] def encode(value: Option[A], out: JsonWriter, state: EncodeState): Unit =
      value match {
        case Some(item) => element.encode(item, out, state)
        case None       => out.writeNull()
      }
  }

  given [A](using element: JsonRW[A]): JsonRW[List[A]] with {
    override private[tupson] def kinds: Int = JsonKinds.Array

    override private[tupson] def default: Option[List[A]] = Some(Nil)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): List[A] =
      readArray(in, ctx, element, "List", List.empty[A])(List.newBuilder[A])

    private[tupson] def encode(value: List[A], out: JsonWriter, state: EncodeState): Unit = {
      val children = state.nested
      out.writeArrayStart()
      var remaining = value
      while remaining.nonEmpty do {
        element.encode(remaining.head, out, children)
        remaining = remaining.tail
      }
      out.writeArrayEnd()
    }
  }

  given [A](using element: JsonRW[A]): JsonRW[Set[A]] with {
    override private[tupson] def kinds: Int = JsonKinds.Array

    override private[tupson] def default: Option[Set[A]] = Some(Set.empty)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Set[A] =
      readArray(in, ctx, element, "Set", Set.empty[A])(Set.newBuilder[A])

    private[tupson] def encode(value: Set[A], out: JsonWriter, state: EncodeState): Unit =
      TupsonWriter.writeArray(value.iterator, out, state, element)
  }

  given [A: ClassTag](using element: JsonRW[A]): JsonRW[Array[A]] with {
    override private[tupson] def kinds: Int = JsonKinds.Array

    override private[tupson] def default: Option[Array[A]] = Some(Array.empty)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Array[A] =
      readArray(in, ctx, element, "Array", Array.empty[A])(Array.newBuilder[A])

    private[tupson] def encode(value: Array[A], out: JsonWriter, state: EncodeState): Unit = {
      val children = state.nested
      out.writeArrayStart()
      var index = 0
      while index < value.length do {
        element.encode(value(index), out, children)
        index = index + 1
      }
      out.writeArrayEnd()
    }
  }

  given [A](using element: JsonRW[A]): JsonRW[Map[String, A]] with {
    override private[tupson] def kinds: Int = JsonKinds.Object

    override private[tupson] def default: Option[Map[String, A]] = Some(Map.empty)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Map[String, A] =
      readToken(in, ctx, "Map", Map.empty[String, A])(_ == '{') {
        in.nextToken()
        if in.isNextToken('}') then Map.empty
        else {
          in.rollbackToken()
          val entries = Map.newBuilder[String, A]
          val keys = HashSet.empty[String]
          val before = ctx.errorCount
          readObjectMembers(in)(in.readKeyAsString()) { key =>
            if !keys.add(key) then ctx.duplicateKey(key)
            if ctx.errorCount == before then {
              val value = ctx.withField(key)(element.decode(in, ctx))
              if ctx.errorCount == before then entries.addOne((key, value))
            } else skipValue(in)
          }
          if ctx.errorCount == before then entries.result() else Map.empty
        }
      }

    private[tupson] def encode(value: Map[String, A], out: JsonWriter, state: EncodeState): Unit =
      TupsonWriter.writeObject(value, out, state, element)
  }

  /** A codec for values jsoniter reads and writes itself as JSON strings. */
  private def parsedString[A](expectedName: String, exampleText: String)(read: JsonReader => A)(
      write: (JsonWriter, A) => Unit
  ): JsonRW[A] =
    new JsonRW[A] {
      override private[tupson] def kinds: Int = JsonKinds.String
      override private[tupson] def example: String = exampleText

      private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A =
        readParsedString(in, ctx, expectedName, exampleText)(read(in))

      private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit =
        write(out, value)
    }

  private[tupson] def stringValue[A](expected: String)(parse: String => A): JsonRW[A] =
    stringValue(expected, parse, _.toString)

  /** A codec for values written as strings; `example` shows the expected form in errors. */
  private[tupson] def stringValue[A](expected: String, example: String)(parse: String => A): JsonRW[A] =
    stringValue(expected, parse, _.toString, example)

  private[tupson] def stringValue[A](
      expected: String,
      parse: String => A,
      render: A => String,
      example: String = null
  ): JsonRW[A] = {
    val exampleValue = example
    new JsonRW[A] {
      override private[tupson] def kinds: Int = JsonKinds.String
      override private[tupson] def example: String = exampleValue

      private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A =
        readStringValue(in, ctx, expected, example)(parse)

      private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit =
        out.writeVal(render(value))
    }
  }
}

private[tupson] trait LowPriorityJsonRWInstances {
  // Prefer the List codec when a contravariant consumer can use either collection type.
  given [A](using element: JsonRW[A]): JsonRW[Seq[A]] with {
    override private[tupson] def kinds: Int = JsonKinds.Array

    override private[tupson] def default: Option[Seq[A]] = Some(Seq.empty)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Seq[A] =
      readArray(in, ctx, element, "Seq", Seq.empty[A])(Seq.newBuilder[A])

    private[tupson] def encode(value: Seq[A], out: JsonWriter, state: EncodeState): Unit =
      TupsonWriter.writeArray(value.iterator, out, state, element)
  }

  inline given [A <: String | Char | Boolean | Int | Long | Float | Double](using ValueOf[A]): JsonRW[A] =
    JsonRWLiteral.derived[A]

  inline given [A <: AnyNamedTuple](using A <:< AnyNamedTuple): JsonRW[A] =
    JsonRWNamedTuple.derived[A]
}

/** A codec with a name and an example for wrong-type errors; see JsonRW.withName and JsonRW.withExample. Either may be
  * null.
  */
private[tupson] final class DescribedCodec[A](val inner: JsonRW[A], val name: String, val exampleText: String)
    extends JsonRW[A] {
  override private[tupson] def kinds: Int = inner.kinds
  override private[tupson] def example: String = if exampleText != null then exampleText else inner.example
  override private[tupson] def default: Option[A] = inner.default
  override private[tupson] def shouldWriteField(value: A): Boolean = inner.shouldWriteField(value)
  override private[tupson] def isNone(value: A): Boolean = inner.isNone(value)

  private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A = {
    val token = in.nextToken()
    in.rollbackToken()
    if (JsonKinds.of(token) & kinds) != 0 then inner.decode(in, ctx)
    else if name != null then {
      TupsonReader.mismatch(in, ctx, token, name, example)
      null.asInstanceOf[A]
    } else {
      // No name: keep the one the inner codec reports, and put this example in its message.
      val before = ctx.errorCount
      val value = inner.decode(in, ctx)
      ctx.replaceErrorsAfter(before)(_.map { error =>
        error.msg match {
          case DescribedCodec.WrongType(expected, _, got) =>
            error.copy(msg = s"expected $expected like '$exampleText'$got")
          case _ => error
        }
      })
      value
    }
  }

  private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit = inner.encode(value, out, state)
}

private[tupson] object DescribedCodec {
  private val WrongType = """expected (.+?)( like '.*')?(, got .+)""".r
}
