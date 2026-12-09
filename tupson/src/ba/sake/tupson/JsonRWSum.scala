package ba.sake.tupson

import scala.deriving.Mirror
import scala.quoted.*
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

private[tupson] object JsonRWSum {

  /** A leaf case at compile time: one of its JSON names, and its full type name. */
  private type Leaf = (name: String, fullName: String)

  /** A case at runtime: its JSON name first, then its aliases. */
  type Case[V] = (names: List[String], value: V)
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

    def entries[Cases: Type, Names: Type]: List[(names: List[String], entry: Expr[Case[A]])] =
      (Type.of[Cases], Type.of[Names]) match {
        case ('[EmptyTuple], '[EmptyTuple])         => Nil
        case ('[element *: tail], '[name *: names]) =>
          val label = Type.valueOfConstant[name] match {
            case Some(value: String) => value
            case _                   => report.errorAndAbort(s"Cannot resolve enum label ${Type.show[name]}")
          }
          val singleton = Expr.summon[ValueOf[element]].getOrElse {
            report.errorAndAbort(s"Cannot resolve enum case ${Type.show[element]}")
          }
          val wireNames = caseNames(TypeRepr.of[element], label)
          val entry = '{ (names = ${ Expr(wireNames) }, value = $singleton.value.asInstanceOf[A]) }
          (names = wireNames, entry = entry) :: entries[tail, names]
        case _ => report.errorAndAbort(s"Cannot resolve enum cases for ${Type.show[A]}")
      }

    val cases = entries[Elements, Labels]
    cases.flatMap(_.names).groupBy(identity).collectFirst { case (name, all) if all.size > 1 => name }.foreach { name =>
      report.errorAndAbort(s"Duplicate enum case name '$name' in ${Type.show[A]}")
    }
    '{ new EnumCodec[A]($sum, ${ Expr.ofList(cases.map(_.entry)) }) }
  }

  private def deriveTagged[A: Type, Elements: Type, Labels: Type](sum: Expr[Mirror.SumOf[A]])(using
      Quotes
  ): Expr[JsonRW[A]] = {
    import quotes.reflect.*

    val tagKey = discriminator(TypeRepr.of[A].dealias.typeSymbol).getOrElse("@type")
    val result = tagged[A, Elements, Labels](sum, tagKey)
    // A case reachable through two nested sealed types is one leaf; two different cases can't share a label.
    result.leaves.distinct.groupBy(_.name).collectFirst { case (label, cases) if cases.size > 1 => label }.foreach {
      label =>
        report.errorAndAbort(s"Duplicate subtype label '$label' in ${Type.show[A]}: nested sealed types are flattened")
    }
    result.codec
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

  /** The JSON names of a case: its `@named` name, else its Scala label, then its aliases. A class case carries the
    * annotation on its class, a singleton enum case on its val.
    */
  private def caseNames(using Quotes)(tpe: quotes.reflect.TypeRepr, label: String): List[String] = {
    import quotes.reflect.*
    val annotationSymbol = TypeRepr.of[named].typeSymbol
    val annotation = List(tpe.termSymbol, tpe.typeSymbol).iterator
      .filter(_ != Symbol.noSymbol)
      .flatMap(_.getAnnotation(annotationSymbol))
      .nextOption()
    annotation match {
      case None                        => List(label)
      case Some(tree @ Apply(_, args)) =>
        def literal(term: Term): String = term.asExprOf[String].value.getOrElse {
          report.errorAndAbort("@named requires string literals", term.pos)
        }
        def literals(term: Term): List[String] = term match {
          case Inlined(_, Nil, inner)                      => literals(inner)
          case _ if term.symbol.name.contains("$default$") => Nil
          case _                                           =>
            term.asExpr match {
              case '{ Seq(${ Varargs(values) }*) }  => values.map(value => literal(value.asTerm)).toList
              case '{ List(${ Varargs(values) }*) } => values.map(value => literal(value.asTerm)).toList
              case '{ Nil }                         => Nil
              case _ => report.errorAndAbort("@named aliases must be a Seq of string literals", term.pos)
            }
        }
        val byName = args.zipWithIndex.map {
          case (NamedArg(name, value), _) => name -> value
          case (value, 0)                 => "name" -> value
          case (value, _)                 => "aliases" -> value
        }.toMap
        val name = byName.get("name").map(literal).getOrElse {
          report.errorAndAbort("Cannot resolve the @named name", tree.pos)
        }
        val aliases = byName.get("aliases").map(literals).getOrElse(Nil)
        (name :: aliases).groupBy(identity).collectFirst { case (repeated, all) if all.size > 1 => repeated }.foreach {
          repeated => report.errorAndAbort(s"@named of ${tpe.show} repeats the name '$repeated'", tree.pos)
        }
        name :: aliases
      case Some(other) => report.errorAndAbort("Cannot resolve the @named annotation", other.pos)
    }
  }

  /** The codec of sum type S and its leaf cases, as labels and full type names. A case that is itself a sealed sum gets
    * a nested codec: its leaves are tagged by their own labels, as if declared directly in S.
    */
  private def tagged[S: Type, Elements: Type, Labels: Type](sum: Expr[Mirror.SumOf[S]], tagKey: String)(using
      Quotes
  ): (leaves: List[Leaf], codec: Expr[JsonRW[S]]) = {
    import quotes.reflect.*

    def entries[Cases: Type, Names: Type]: List[(leaves: List[Leaf], entry: Expr[Case[JsonRW[S]]])] =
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
          val wireNames = caseNames(tpe, label)
          if nested && wireNames != List(label) then
            report.errorAndAbort(s"@named has no effect on nested sealed type ${Type.show[element]}: name its cases")
          val result: (leaves: List[Leaf], codec: Expr[JsonRW[element]]) =
            if nested then nestedSum[element](symbol)
            else
              (
                leaves = wireNames.map(name => (name = name, fullName = symbol.fullName)),
                codec = JsonRWProduct.derive[element](Some(tagKey -> wireNames.head))
              )
          val entry = '{ (names = ${ Expr(wireNames) }, value = ${ result.codec }.asInstanceOf[JsonRW[S]]) }
          (leaves = result.leaves, entry = entry) :: entries[tail, names]
        case _ => report.errorAndAbort(s"Cannot resolve subtypes for ${Type.show[S]}")
      }

    def nestedSum[E: Type](symbol: Symbol): (leaves: List[Leaf], codec: Expr[JsonRW[E]]) = {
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
    val codec = '{ new TaggedCodec[S]($sum, ${ Expr(tagKey) }, ${ Expr.ofList(cases.map(_.entry)) }) }
    (leaves = cases.flatMap(_.leaves), codec = codec)
  }

  /** `cases` in ordinal order. */
  final class EnumCodec[A](mirror: Mirror.SumOf[A], cases: List[Case[A]]) extends JsonRW[A] {
    override private[tupson] def kinds: Int = JsonKinds.String
    private val values = cases.flatMap(c => c.names.map(_ -> c.value)).toMap
    private val names = cases.iterator.map(_.names.head).toArray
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
      cases: List[Case[JsonRW[A]]]
  ) extends JsonRW[A] {
    override private[tupson] def kinds: Int = JsonKinds.Object
    // A case reachable through two nested sealed types appears twice, with equal codecs: keep one.
    private[tupson] val leaves: List[Case[JsonRW[A]]] = cases
      .flatMap { c =>
        c.value match {
          case nested: TaggedCodec[?] => nested.leaves.asInstanceOf[List[Case[JsonRW[A]]]]
          case _                      => List(c)
        }
      }
      .distinctBy(_.names.head)
    private val codecsByTag = leaves.flatMap(leaf => leaf.names.map(_ -> leaf.value)).toMap
    private val codecsByOrdinal = cases.iterator.map(_.value).toArray
    // Errors and suggestions name only the current names, not aliases.
    private val tags = leaves.iterator.map(_.names.head).toArray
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
