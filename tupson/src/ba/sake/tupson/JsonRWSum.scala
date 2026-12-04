package ba.sake.tupson

import scala.deriving.Mirror
import scala.quoted.*
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

private[tupson] object JsonRWSum {
  inline def derived[A](inline mirror: Mirror.SumOf[A]): JsonRW[A] = ${ derive[A]('mirror) }

  private def derive[A: Type](mirror: Expr[Mirror.SumOf[A]])(using Quotes): Expr[JsonRW[A]] =
    mirror match {
      case '{
            $sum: Mirror.SumOf[A] {
              type MirroredElemTypes = elements
              type MirroredElemLabels = labels
            }
          } =>
        import quotes.reflect.*
        val model = TypeRepr.of[A].dealias.typeSymbol
        if model.flags.is(Flags.Enum) && model.companionClass.methodMember("values").nonEmpty then
          deriveEnum[A, elements, labels](sum)
        else deriveTagged[A, elements, labels](sum)
      case _ => quotes.reflect.report.errorAndAbort(s"Cannot resolve sum cases for ${Type.show[A]}")
    }

  private def deriveEnum[A: Type, Elements: Type, Labels: Type](sum: Expr[Mirror.SumOf[A]])(using
      Quotes
  ): Expr[JsonRW[A]] = {
    import quotes.reflect.*

    def entries[Cases: Type, Names: Type]: List[Expr[(String, A)]] =
      (Type.of[Cases], Type.of[Names]) match {
        case ('[EmptyTuple], '[EmptyTuple])         => Nil
        case ('[element *: tail], '[name *: names]) =>
          val label = Type.valueOfConstant[name] match {
            case Some(value: String) => Expr(value)
            case _                   => report.errorAndAbort(s"Cannot resolve enum label ${Type.show[name]}")
          }
          val singleton = Expr.summon[ValueOf[element]].getOrElse {
            report.errorAndAbort(s"Cannot resolve enum case ${Type.show[element]}")
          }
          '{ ($label, $singleton.value.asInstanceOf[A]) } :: entries[tail, names]
        case _ => report.errorAndAbort(s"Cannot resolve enum cases for ${Type.show[A]}")
      }

    val cases = Expr.ofList(entries[Elements, Labels])
    '{ new EnumCodec[A]($sum, $cases) }
  }

  private def deriveTagged[A: Type, Elements: Type, Labels: Type](sum: Expr[Mirror.SumOf[A]])(using
      Quotes
  ): Expr[JsonRW[A]] = {
    import quotes.reflect.*

    val tagKey = discriminator(TypeRepr.of[A].dealias.typeSymbol).getOrElse("@type")
    val (leaves, codec) = tagged[A, Elements, Labels](sum, tagKey)
    // A case reachable through two nested sealed types is one leaf; two different cases can't share a label.
    leaves.distinct.groupBy(_._1).collectFirst { case (label, cases) if cases.size > 1 => label }.foreach { label =>
      report.errorAndAbort(s"Duplicate subtype label '$label' in ${Type.show[A]}: nested sealed types are flattened")
    }
    codec
  }

  private def discriminator(using Quotes)(model: quotes.reflect.Symbol): Option[String] = {
    import quotes.reflect.*
    model.getAnnotation(TypeRepr.of[discriminator].typeSymbol).map {
      case Apply(_, List(argument)) =>
        val name = argument match {
          case NamedArg(_, value) => value
          case value              => value
        }
        name.asExprOf[String].value.getOrElse {
          report.errorAndAbort("JsonRW requires a compile-time constant discriminator name", name.pos)
        }
      case other => report.errorAndAbort("Cannot resolve the JsonRW discriminator name", other.pos)
    }
  }

  /** The codec of sum type S and its leaf cases, as labels and full type names. A case that is itself a sealed sum gets
    * a nested codec: its leaves are tagged by their own labels, as if declared directly in S.
    */
  private def tagged[S: Type, Elements: Type, Labels: Type](sum: Expr[Mirror.SumOf[S]], tagKey: String)(using
      Quotes
  ): (List[(String, String)], Expr[JsonRW[S]]) = {
    import quotes.reflect.*

    def entries[Cases: Type, Names: Type]: List[(List[(String, String)], Expr[(String, JsonRW[S])])] =
      (Type.of[Cases], Type.of[Names]) match {
        case ('[EmptyTuple], '[EmptyTuple])         => Nil
        case ('[element *: tail], '[name *: names]) =>
          val label = Type.valueOfConstant[name] match {
            case Some(value: String) => value
            case _                   => report.errorAndAbort(s"Cannot resolve subtype label ${Type.show[name]}")
          }
          val tpe = TypeRepr.of[element].dealias
          val symbol = tpe.typeSymbol
          val flags = symbol.flags
          val nested = !(tpe <:< TypeRepr.of[scala.Singleton]) && flags.is(Flags.Sealed) && !flags.is(Flags.Case) &&
            (flags.is(Flags.Trait) || flags.is(Flags.Abstract))
          val (labels, codec) =
            if nested then nestedSum[element](symbol)
            else (List(label -> symbol.fullName), JsonRWProduct.derive[element](Some(tagKey -> label)))
          (labels, '{ (${ Expr(label) }, $codec.asInstanceOf[JsonRW[S]]) }) :: entries[tail, names]
        case _ => report.errorAndAbort(s"Cannot resolve subtypes for ${Type.show[S]}")
      }

    def nestedSum[E: Type](symbol: Symbol): (List[(String, String)], Expr[JsonRW[E]]) = {
      discriminator(symbol).filter(_ != tagKey).foreach { key =>
        report.errorAndAbort(
          s"Discriminator '$key' of nested sealed type ${Type.show[E]} conflicts with '$tagKey' of ${Type.show[S]}"
        )
      }
      Expr.summon[Mirror.SumOf[E]] match {
        case Some('{
              $mirror: Mirror.SumOf[E] {
                type MirroredElemTypes = elements
                type MirroredElemLabels = labels
              }
            }) =>
          tagged[E, elements, labels](mirror, tagKey)
        case _ => report.errorAndAbort(s"Cannot resolve sum cases for nested sealed type ${Type.show[E]}")
      }
    }

    val cases = entries[Elements, Labels]
    (cases.flatMap(_._1), '{ new TaggedCodec[S]($sum, ${ Expr(tagKey) }, ${ Expr.ofList(cases.map(_._2)) }) })
  }

  final class EnumCodec[A](mirror: Mirror.SumOf[A], cases: List[(String, A)]) extends JsonRW[A] {
    override private[tupson] def kinds: Int = JsonKinds.String
    private val values = cases.toMap
    private val names = cases.iterator.map(_._1).toArray
    private val expected = TupsonReader.oneOf(names)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A =
      TupsonReader.readToken(in, ctx, "String", null.asInstanceOf[A])(_ == '"') {
        val name = in.readString(null)
        val value = values.getOrElse(name, null.asInstanceOf[A])
        if value == null then ctx.fail(expected, Some(name.toJson().take(100)), TupsonReader.didYouMean(name, names))
        value
      }

    private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit =
      out.writeVal(names(mirror.ordinal(value)))
  }

  /** `cases` in ordinal order. A case whose codec is a nested TaggedCodec (a nested sealed type) contributes its leaf
    * cases to the tags this codec reads, and writes values through that codec.
    */
  final class TaggedCodec[A](
      mirror: Mirror.SumOf[A],
      tagKey: String,
      cases: List[(String, JsonRW[A])]
  ) extends JsonRW[A] {
    override private[tupson] def kinds: Int = JsonKinds.Object
    // A case reachable through two nested sealed types appears twice, with equal codecs: keep one.
    private[tupson] val leaves: List[(String, JsonRW[A])] = cases
      .flatMap {
        case (_, nested: TaggedCodec[?]) => nested.leaves.asInstanceOf[List[(String, JsonRW[A])]]
        case leaf                        => List(leaf)
      }
      .distinctBy(_._1)
    private val codecsByTag = leaves.toMap
    private val codecsByOrdinal = cases.iterator.map(_._2).toArray
    private val tags = leaves.iterator.map(_._1).toArray
    private val expected = TupsonReader.oneOf(tags)

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A =
      TupsonReader.readToken(in, ctx, "Object", null.asInstanceOf[A])(_ == '{') {
        val tag = TupsonReader.readDiscriminator(in, ctx, tagKey)
        if tag == null then {
          TupsonReader.skipTaggedObject(in, ctx, tagKey)
          null.asInstanceOf[A]
        } else {
          val codec = codecsByTag.getOrElse(tag, null)
          if codec != null then codec.decode(in, ctx)
          else {
            TupsonReader.skipTaggedObject(in, ctx, tagKey)
            ctx.withField(tagKey)(
              ctx.fail(expected, Some(tag.toJson().take(100)), TupsonReader.didYouMean(tag, tags))
            )
            null.asInstanceOf[A]
          }
        }
      }

    private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit =
      codecsByOrdinal(mirror.ordinal(value)).encode(value, out, state)
  }
}
