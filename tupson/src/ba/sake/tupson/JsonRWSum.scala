package ba.sake.tupson

import scala.deriving.Mirror
import scala.quoted.*
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext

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
        case ('[EmptyTuple], '[EmptyTuple]) => Nil
        case ('[element *: tail], '[name *: names]) =>
          val label = Type.valueOfConstant[name] match {
            case Some(value: String) => Expr(value)
            case _ => report.errorAndAbort(s"Cannot resolve enum label ${Type.show[name]}")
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

    val model = TypeRepr.of[A].dealias.typeSymbol
    val annotation = model.getAnnotation(TypeRepr.of[discriminator].typeSymbol)
    val tagKey = annotation match {
      case None => "@type"
      case Some(Apply(_, List(argument))) =>
        val name = argument match {
          case NamedArg(_, value) => value
          case value              => value
        }
        name.asExprOf[String].value.getOrElse {
          report.errorAndAbort("JsonRW requires a compile-time constant discriminator name", name.pos)
        }
      case Some(other) =>
        report.errorAndAbort("Cannot resolve the JsonRW discriminator name", other.pos)
    }
    def entries[Cases: Type, Names: Type]: List[Expr[(String, JsonRW[A])]] =
      (Type.of[Cases], Type.of[Names]) match {
        case ('[EmptyTuple], '[EmptyTuple]) => Nil
        case ('[element *: tail], '[name *: names]) =>
          val label = Type.valueOfConstant[name] match {
            case Some(value: String) => value
            case _ => report.errorAndAbort(s"Cannot resolve subtype label ${Type.show[name]}")
          }
          val codec = JsonRWProduct.derive[element](Some(tagKey -> label))
          val named = '{ (${ Expr(label) }, $codec.asInstanceOf[JsonRW[A]]) }
          named :: entries[tail, names]
        case _ => report.errorAndAbort(s"Cannot resolve subtypes for ${Type.show[A]}")
      }

    val cases = Expr.ofList(entries[Elements, Labels])
    '{ new TaggedCodec[A]($sum, ${ Expr(tagKey) }, $cases) }
  }

  final class EnumCodec[A](mirror: Mirror.SumOf[A], cases: List[(String, A)]) extends JsonRW[A] {
    private val values = cases.toMap
    private val names = cases.iterator.map(_._1).toArray
    private val possibleValues = names.iterator.map(name => s"'$name'").mkString(", ")

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A =
      TupsonReader.readToken(in, ctx, "String", null.asInstanceOf[A])(_ == '"') {
        val name = in.readString(null)
        val value = values.getOrElse(name, null.asInstanceOf[A])
        if value == null then ctx.fail(s"should be one of $possibleValues", Some(name))
        value
      }

    private[tupson] def encode(value: A, out: JsonWriter, sort: Boolean): Unit =
      out.writeVal(names(mirror.ordinal(value)))
  }

  final class TaggedCodec[A](
      mirror: Mirror.SumOf[A],
      tagKey: String,
      cases: List[(String, JsonRW[A])]
  ) extends JsonRW[A] {
    private val codecsByTag = cases.toMap
    private val codecsByOrdinal = cases.iterator.map(_._2).toArray
    private val possibleValues = cases.iterator.map((name, _) => s"'$name'").mkString(", ")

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
            ctx.withField(tagKey)(ctx.fail(s"should be one of $possibleValues", Some(tag)))
            null.asInstanceOf[A]
          }
        }
      }

    private[tupson] def encode(value: A, out: JsonWriter, sort: Boolean): Unit =
      codecsByOrdinal(mirror.ordinal(value)).encode(value, out, sort)
  }
}
