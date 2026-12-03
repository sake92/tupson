package ba.sake.tupson

import scala.quoted.*
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonReaderException, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

private[tupson] object JsonRWUnion {
  inline def derived[A]: JsonRW[A] = ${ derive[A] }

  private def derive[A: Type](using Quotes): Expr[JsonRW[A]] = {
    import quotes.reflect.*

    TypeRepr.of[A].dealias match {
      case OrType(left, right) =>
        (left.asType, right.asType) match {
          case ('[l], '[r]) =>
            val leftCodec = Expr.summon[JsonRW[l]].getOrElse {
              report.errorAndAbort(s"No JsonRW[${Type.show[l]}] for union ${Type.show[A]}")
            }
            val rightCodec = Expr.summon[JsonRW[r]].getOrElse {
              report.errorAndAbort(s"No JsonRW[${Type.show[r]}] for union ${Type.show[A]}")
            }
            '{
              new UnionCodec[A](
                $leftCodec.asInstanceOf[JsonRW[A]],
                $rightCodec.asInstanceOf[JsonRW[A]],
                value => value.isInstanceOf[l]
              )
            }
          case _ => report.errorAndAbort(s"Cannot resolve union alternatives for ${Type.show[A]}")
        }
      case _ => report.errorAndAbort(s"Cannot derive a JsonRW union codec for ${Type.show[A]}")
    }
  }

  object UnionCodec {
    private val ShouldBe = """should be (.+?)( but it is .+)?""".r

    /** One error when both alternatives rejected the value at the same path, otherwise all of them. */
    def merge(left: Vector[ParseError], right: Vector[ParseError]): Vector[ParseError] =
      (left, right) match {
        // Codecs differ in how they show a rejected value (raw JSON or the parsed value): keep the left one.
        case (Vector(l), Vector(r)) if l.path == r.path =>
          Vector(l.copy(msg = mergeMessages(l.msg, r.msg)))
        // Both alternatives can fail on the same inner value: report each error once.
        case _ => left ++ right.filterNot(left.contains)
      }

    // "should be Int but it is Boolean" + "should be String but it is Boolean"
    // -> "should be Int or String but it is Boolean";
    // "should be literal value 'a'" + "should be literal value 'b'" -> "should be literal value 'a' or 'b'"
    private def mergeMessages(left: String, right: String): String = (left, right) match {
      case (ShouldBe(l, actual), ShouldBe(r, other)) if actual == other =>
        val expected = (l.split(" or ") ++ r.drop(sharedWords(l, r)).split(" or ")).distinct.mkString(" or ")
        s"should be $expected${Option(actual).getOrElse("")}"
      case _ => (left.split(", or ") ++ right.split(", or ")).distinct.mkString(", or ")
    }

    // Length of the whole words `right` starts with that `left` also starts with.
    private def sharedWords(left: String, right: String): Int = {
      val common = left.lazyZip(right).takeWhile(_ == _).size
      right.lastIndexOf(' ', common - 1) + 1
    }
  }

  /** Equal to another union codec with the same alternative codecs: each derivation of a union type makes its own
    * codec, and decodingUnion shares results between equal ones.
    */
  final class UnionCodec[A](
      private val left: JsonRW[A],
      private val right: JsonRW[A],
      isLeft: A => Boolean
  ) extends JsonRW[A] {
    // The alternatives' kinds, read on first use: a recursive codec may not be built yet when this one is.
    private var leftKinds = -1
    private var rightKinds = -1

    override private[tupson] def kinds: Int = left.kinds | right.kinds

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A = {
      if leftKinds < 0 then {
        leftKinds = left.kinds
        rightKinds = right.kinds
      }
      val kind = JsonKinds.of(in.nextToken())
      in.rollbackToken()
      val leftFits = (leftKinds & kind) != 0
      val rightFits = (rightKinds & kind) != 0
      // When the next token rules out one alternative, the other one reads the value directly.
      if leftFits && !rightFits then left.decode(in, ctx)
      else if rightFits && !leftFits then right.decode(in, ctx)
      else {
        if ctx.unions == null then ctx.unions = new UnionResults
        ctx.unions.decode(this, in, ctx, () => decodeAlternatives(in, ctx))
      }
    }

    private def decodeAlternatives(in: JsonReader, ctx: DecodeContext): A = {
      // Each attempt gets its own reader because tagged sums can use a reader mark.
      val json = in.readRawValAsBytes()
      val before = ctx.errorCount
      val path = ctx.pathMark
      try {
        val value = TupsonReader.replay(json, left, ctx)
        if ctx.errorCount == before then return value
      } catch {
        case duplicate: DuplicateKeyException            => throw duplicate
        case _: TupsonException | _: JsonReaderException => ctx.resetPath(path)
      }

      // If the right alternative fails too, report why each one did.
      val leftErrors = ctx.takeErrorsAfter(before)
      val value = TupsonReader.replay(json, right, ctx)
      if ctx.errorCount != before then ctx.replaceErrorsAfter(before)(UnionCodec.merge(leftErrors, _))
      value
    }

    override def equals(other: Any): Boolean = other match {
      case that: UnionCodec[?] => left == that.left && right == that.right
      case _                   => false
    }

    override def hashCode: Int = 31 * left.hashCode + right.hashCode

    private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit = {
      val codec = if isLeft(value) then left else right
      codec.encode(value, out, state)
    }
  }
}
