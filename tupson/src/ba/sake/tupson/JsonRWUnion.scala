package ba.sake.tupson

import scala.quoted.*
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonReaderException, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

private[tupson] object JsonRWUnion {
  inline def derived[A]: JsonRW[A] = ${ derive[A] }

  private def derive[A: Type](using Quotes): Expr[JsonRW[A]] = {
    import quotes.reflect.*

    checkWritable[A]

    TypeRepr.of[A].dealias match {
      case OrType(left, right) =>
        (left.asType, right.asType) match {
          case ('[l], '[r]) =>
            val leftCodec = Implicits.search(TypeRepr.of[JsonRW[l]]) match {
              case found: ImplicitSearchSuccess  => found.tree.asExprOf[JsonRW[l]]
              case failed: ImplicitSearchFailure =>
                report.errorAndAbort(s"No JsonRW[${Type.show[l]}] for union ${Type.show[A]}: ${failed.explanation}")
            }
            val rightCodec = Implicits.search(TypeRepr.of[JsonRW[r]]) match {
              case found: ImplicitSearchSuccess  => found.tree.asExprOf[JsonRW[r]]
              case failed: ImplicitSearchFailure =>
                report.errorAndAbort(s"No JsonRW[${Type.show[r]}] for union ${Type.show[A]}: ${failed.explanation}")
            }
            '{
              new UnionCodec[A](
                $leftCodec.asInstanceOf[JsonRW[A]],
                $rightCodec.asInstanceOf[JsonRW[A]],
                value => value.isInstanceOf[l @unchecked] // checkWritable rejects unions where this is unsafe
              )
            }
          case _ => report.errorAndAbort(s"Cannot resolve union alternatives for ${Type.show[A]}")
        }
      case _ => report.errorAndAbort(s"Cannot derive a JsonRW union codec for ${Type.show[A]}")
    }
  }

  /** Writing picks an alternative with an `isInstanceOf` test, which only sees the erased class. When an alternative's
    * test is unchecked (type arguments, an opaque type such as a named tuple, an abstract type) and a later one can be
    * an instance of the same class, its values would go to the wrong codec and fail with a ClassCastException. Reject
    * such unions here instead.
    */
  private def checkWritable[A: Type](using Quotes): Unit = {
    import quotes.reflect.*

    def alternatives(tpe: TypeRepr): List[TypeRepr] = tpe.dealias match {
      case OrType(left, right) => alternatives(left) ++ alternatives(right)
      case other               => List(other)
    }

    // The erased class of a type, and whether isInstanceOf tests it exactly.
    def runtimeClass(tpe: TypeRepr): (Symbol, Boolean) = tpe.dealias match {
      case ConstantType(_) | _: TermRef => (tpe.widen.classSymbol.getOrElse(defn.AnyClass), true)
      case ref: TypeRef if ref.typeSymbol.flags.is(Flags.Opaque) => (runtimeClass(ref.translucentSuperType)._1, false)
      case AppliedType(tycon: TypeRef, args) if tycon.typeSymbol.flags.is(Flags.Opaque) =>
        (runtimeClass(tycon.translucentSuperType.appliedTo(args))._1, false)
      case AppliedType(tycon, _) => (tycon.classSymbol.getOrElse(defn.AnyClass), false)
      case other                 =>
        other.classSymbol match {
          case Some(cls) => (cls, true)
          case None      => (defn.AnyClass, false)
        }
    }

    def overlaps(a: Symbol, b: Symbol): Boolean =
      a.typeRef.derivesFrom(b) || b.typeRef.derivesFrom(a)

    def show(tpe: TypeRepr): String = tpe.show(using Printer.TypeReprShortCode)

    val alts = alternatives(TypeRepr.of[A]).filterNot(_ =:= TypeRepr.of[Null])
    val classes = alts.map(runtimeClass)
    for {
      (left, i) <- alts.zipWithIndex
      (leftClass, exact) = classes(i)
      if !exact
      (right, j) <- alts.zipWithIndex.drop(i + 1)
      if overlaps(leftClass, classes(j)._1)
    } report.errorAndAbort(
      s"Cannot write union ${show(TypeRepr.of[A])}: ${show(left)} and ${show(right)} can't be told apart at runtime. " +
        s"Writing can only check that a value is a ${leftClass.name}, and both can be one. " +
        "Wrap them in distinct case classes, or use a sealed trait or enum."
    )
  }

  object UnionCodec {
    private val Expected = """expected (.+?)(, got .+)?""".r

    /** One error when both alternatives rejected the value at the same path, otherwise all of them. */
    def merge(left: Vector[ParseError], right: Vector[ParseError]): Vector[ParseError] =
      (left, right) match {
        // Codecs differ in how they show a rejected value (raw JSON or the parsed value): keep the left one.
        case (Vector(l), Vector(r)) if l.path == r.path =>
          Vector(l.copy(msg = mergeMessages(l.msg, r.msg)))
        // Both alternatives can fail on the same inner value: report each error once.
        case _ => left ++ right.filterNot(left.contains)
      }

    // "expected Int, got true" + "expected String, got true" -> "expected Int or String, got true";
    // "expected "a", got "c"" + "expected "b", got "c"" -> "expected "a" or "b", got "c""
    private def mergeMessages(left: String, right: String): String = (left, right) match {
      case (Expected(l, got), Expected(r, other)) if got == other =>
        val expected = (l.split(" or ") ++ r.drop(sharedWords(l, r)).split(" or ")).distinct.mkString(" or ")
        s"expected $expected${Option(got).getOrElse("")}"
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

    // A missing key reads as the leftmost alternative's default, as parsing tries alternatives left to right.
    override private[tupson] def default: Option[A] = left.default.orElse(right.default)

    override private[tupson] def isNone(value: A): Boolean =
      if isLeft(value) then left.isNone(value) else right.isNone(value)

    override private[tupson] def shouldWriteField(value: A): Boolean =
      if isLeft(value) then left.shouldWriteField(value) else right.shouldWriteField(value)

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
