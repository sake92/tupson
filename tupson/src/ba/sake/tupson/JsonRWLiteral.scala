package ba.sake.tupson

import scala.compiletime.summonFrom
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

private[tupson] object JsonRWLiteral {

  /** Any value but the literal (wrong value or wrong JSON type) is one error that names the literal. */
  private def expectedLiteral(ctx: DecodeContext, before: Int, message: String): Unit =
    ctx.replaceErrorsAfter(before)(_.take(1).map(_.copy(msg = message)))

  inline def derived[A <: String | Char | Boolean | Int | Long | Float | Double](using valueOf: ValueOf[A]): JsonRW[A] =
    summonFrom {
      case ev: (A <:< String)  => literal(valueOf.value, JsonRW[String])(using ev)
      case ev: (A <:< Char)    => literalChar(valueOf.value)(using ev)
      case ev: (A <:< Boolean) => literal(valueOf.value, JsonRW[Boolean])(using ev)
      case ev: (A <:< Int)     => literal(valueOf.value, JsonRW[Int])(using ev)
      case ev: (A <:< Long)    => literal(valueOf.value, JsonRW[Long])(using ev)
      case ev: (A <:< Float)   => literal(valueOf.value, JsonRW[Float])(using ev)
      case ev: (A <:< Double)  => literal(valueOf.value, JsonRW[Double])(using ev)
    }

  private def literal[A, B](expected: A, codec: JsonRW[B])(using ev: A <:< B): JsonRW[A] =
    new JsonRW[A] {
      private val message = s"should be literal value '$expected'"

      override private[tupson] def kinds: Int = codec.kinds

      private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A = {
        val before = ctx.errorCount
        val value = codec.decode(in, ctx)
        if ctx.errorCount != before then expectedLiteral(ctx, before, message)
        else if value != ev(expected) then ctx.fail(message, Some(value))
        expected
      }

      private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit =
        codec.encode(ev(value), out, state)
    }

  private def literalChar[A](expected: A)(using ev: A <:< Char): JsonRW[A] =
    new JsonRW[A] {
      private val expectedChar = ev(expected)
      private val message = s"should be literal value '$expected'"

      override private[tupson] def kinds: Int = JsonKinds.String

      private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A = {
        val before = ctx.errorCount
        TupsonReader.readToken(in, ctx, "Char", expected)(_ == '"') {
          val text = in.readString(null)
          if text.length != 1 then ctx.fail(message, Some(text))
          else if text.charAt(0) != expectedChar then ctx.fail(message, Some(text.charAt(0)))
          expected
        }
        if ctx.errorCount != before then expectedLiteral(ctx, before, message)
        expected
      }

      private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit =
        out.writeVal(ev(value))
    }
}
