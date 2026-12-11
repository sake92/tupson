package ba.sake.tupson

import scala.collection.immutable.VectorMap
import scala.collection.mutable
import scala.quoted.*
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.{EncodeState, dropNone, nested, sort}

private[tupson] object JsonRWProduct {
  inline def derived[A]: JsonRW[A] = ${ derive[A] }

  private def derive[A: Type](using Quotes): Expr[JsonRW[A]] =
    derive[A](None)

  /** `tag` is the discriminator key and value written first. `firstField` is a field written first instead, also when
    * sorting: a `@fallback` case's field holding the discriminator.
    */
  def derive[A: Type](tag: Option[(String, String)], firstField: Option[String] = None)(using
      Quotes
  ): Expr[JsonRW[A]] = {
    import quotes.reflect.*

    sealed trait FieldKind
    case class Value(codec: Term) extends FieldKind
    case class Flatten(product: Product) extends FieldKind
    case object Other extends FieldKind

    case class Field(
        path: List[Symbol],
        tpe: TypeRepr,
        default: Option[Term],
        kind: FieldKind,
        aliases: List[String],
        // Inside a @flatten field with a default: leaving it out could make the whole flattened value its default.
        inDefaultedFlatten: Boolean = false
    ) {
      def name: String = path.last.name

      /** The keys this field is read from: its name, then its aliases. */
      def keys: List[String] = name :: aliases
      def location: String = path.map(_.name).mkString(".")
    }
    case class Product(tpe: TypeRepr, constructor: Symbol, fields: List[Field])

    /** Where the decoder keeps a field's value until it constructs the product, and whether the field was seen. */
    sealed trait Slot {
      def seen: Term
      def markSeen: Term
      def value: Term
      def assign(value: Term): Term
    }

    /** Local variables: the fastest, for products narrow enough for the JIT to compile (see maxLocalSlots). */
    final case class LocalSlot(valueSymbol: Symbol, seenSymbol: Symbol) extends Slot {
      def seen: Term = Ref(seenSymbol)
      def markSeen: Term = Assign(Ref(seenSymbol), Literal(BooleanConstant(true)))
      def value: Term = Ref(valueSymbol)
      def assign(value: Term): Term = Assign(Ref(valueSymbol), value)
    }

    /** An element of one array of values, and a bit in an array of seen flags. Arrays, not local variables, so the
      * decoder's helper methods (see readField) can share them.
      */
    final case class ArraySlot(values: Symbol, seenBits: Symbol, index: Int, tpe: TypeRepr) extends Slot {
      private def array = Ref(values).asExprOf[Array[Any]]
      private def bits = Ref(seenBits).asExprOf[Array[Long]]
      private def word = Expr(index / 64)
      private def mask = Expr(1L << (index % 64))
      def seen: Term = '{ ($bits($word) & $mask) != 0L }.asTerm
      def markSeen: Term = '{ $bits($word) = $bits($word) | $mask }.asTerm
      def value: Term = tpe.asType match {
        case '[f] => '{ $array(${ Expr(index) }).asInstanceOf[f] }.asTerm
      }
      def assign(value: Term): Term = '{ $array(${ Expr(index) }) = ${ value.asExprOf[Any] } }.asTerm
    }

    def applyTypeArguments(method: Term, model: TypeRepr): Term = (method.tpe.widen, model) match {
      case (_: PolyType, AppliedType(_, arguments)) => TypeApply(method, arguments.map(Inferred(_)))
      case _                                        => method
    }

    def constructorDefault(
        model: TypeRepr,
        parameter: Symbol,
        index: Int,
        location: String
    ): Option[Term] =
      if parameter.flags.is(Flags.HasDefault) then {
        val name = s"$$lessinit$$greater$$default$$${index + 1}"
        val symbol = model.typeSymbol
        val getter = symbol.companionClass.declaredMethod(name).headOption.getOrElse {
          report.errorAndAbort(s"Cannot find constructor default for ${Type.show[A]}.$location")
        }
        val method = applyTypeArguments(Select(Ref(symbol.companionModule), getter), model)
        Some(method.tpe.widen match {
          case _: MethodType => Apply(method, Nil)
          case _             => method
        })
      } else None

    def describe(model: TypeRepr, path: List[Symbol], ancestors: Set[Symbol]): Product = {
      val symbol = model.typeSymbol
      val location = (Type.show[A] :: path.map(_.name)).mkString(".")
      def invalidProduct(): Nothing =
        if path.isEmpty then report.errorAndAbort(s"JsonRW requires a case class with one parameter list: $location")
        else report.errorAndAbort(s"@flatten requires a case class with one parameter list: $location")

      if ancestors.contains(symbol) then report.errorAndAbort(s"Recursive @flatten at $location")
      if !symbol.flags.is(Flags.Case) || path.nonEmpty && model <:< TypeRepr.of[scala.Singleton] then invalidProduct()

      val constructor = symbol.primaryConstructor
      val parameters = constructor.paramSymss.filterNot(_.exists(_.isType))
      val accessors = symbol.caseFields
      if parameters.map(_.map(_.name)) != List(accessors.map(_.name)) then invalidProduct()

      val fields = accessors.zip(parameters.head).zipWithIndex.map { case ((accessor, parameter), index) =>
        val fieldPath = path :+ accessor
        val fieldLocation = s"$location.${accessor.name}"
        val tpe = model.memberType(accessor).widenTermRefByName
        val flattened = parameter.hasAnnotation(TypeRepr.of[flatten].typeSymbol)
        val otherFields = parameter.hasAnnotation(TypeRepr.of[other].typeSymbol)
        if flattened && otherFields then report.errorAndAbort(s"Cannot combine @flatten and @other on $fieldLocation")

        val kind = if flattened then {
          Flatten(describe(tpe.dealias, fieldPath, ancestors + symbol))
        } else if otherFields then {
          if path.nonEmpty then
            report.errorAndAbort(s"@other is not supported inside a flattened product: $fieldLocation")
          if !(tpe =:= TypeRepr.of[Map[String, Json]]) then
            report.errorAndAbort(s"@other requires Map[String, Json]: $fieldLocation")
          Other
        } else
          tpe.asType match {
            case '[f] =>
              Implicits.search(TypeRepr.of[JsonRW[f]]) match {
                case found: ImplicitSearchSuccess  => Value(found.tree)
                case failed: ImplicitSearchFailure =>
                  report.errorAndAbort(s"No JsonRW[${Type.show[f]}] for $fieldLocation: ${failed.explanation}")
              }
          }

        val aliases = MacroAnnotations.aliases(List(parameter), accessor.name, fieldLocation)
        if aliases.nonEmpty && !kind.isInstanceOf[Value] then
          report.errorAndAbort(s"@aliases is not supported on @flatten or @other fields: $fieldLocation")
        val default = constructorDefault(model, parameter, index, fieldPath.map(_.name).mkString("."))
        Field(fieldPath, tpe, default, kind, aliases)
      }
      Product(model, constructor, fields)
    }

    val model = TypeRepr.of[A].dealias
    val singleton = if tag.nonEmpty && model <:< TypeRepr.of[scala.Singleton] then {
      val value = Expr.summon[ValueOf[A]].getOrElse {
        report.errorAndAbort(s"Cannot resolve tagged singleton ${Type.show[A]}")
      }
      Some('{ $value.value })
    } else None
    val product = singleton match {
      case Some(_) => Product(model, Symbol.noSymbol, Nil)
      case None    => describe(model, Nil, Set.empty)
    }

    def wireFields(product: Product, inDefaultedFlatten: Boolean = false): List[Field] =
      product.fields.flatMap { field =>
        field.kind match {
          case Value(_)      => List(field.copy(inDefaultedFlatten = inDefaultedFlatten))
          case Flatten(next) => wireFields(next, inDefaultedFlatten || field.default.nonEmpty)
          case Other         => Nil
        }
      }

    val fields = wireFields(product)
    // See maxLocalSlots.
    val wide = fields.size > maxLocalSlots
    val otherFields = product.fields.filter(_.kind == Other)
    if otherFields.size > 1 then report.errorAndAbort(s"Only one @other field is allowed in ${Type.show[A]}")

    fields.flatMap(field => field.keys.map(_ -> field)).groupBy(_._1).find(_._2.size > 1).foreach { (key, conflicts) =>
      val names = conflicts.map(_._2.location).mkString(", ")
      report.errorAndAbort(s"Duplicate JSON key '$key' in ${Type.show[A]}: $names")
    }
    tag.foreach { (key, _) =>
      fields.find(_.keys.contains(key)).foreach { field =>
        report.errorAndAbort(s"Discriminator '$key' conflicts with a field of ${Type.show[A]}: ${field.location}")
      }
    }

    // The owner of definitions created in the current splice. Generated per-field definitions
    // go into one flat Block: nesting a quote per field makes the generated tree as deep as the
    // product is wide, and the compiler's staging checks overflow the stack on wide case classes.
    def currentOwner(using q: Quotes): Symbol = q.reflect.Symbol.spliceOwner.asInstanceOf[Symbol]

    def cacheCodecs(using Quotes): Expr[JsonRW[A]] = {
      // Field codecs are lazy: a field codec may refer back to this product's given during
      // initialization. One lazy val per field is fastest, but the generated lambdas capture each
      // one as a parameter, so wide products keep them in one lazy array instead (see maxLocalSlots).
      val owner = currentOwner
      val (definitions, codecSource) =
        if !wide then {
          val (defs, refs) = fields.zipWithIndex.map { (field, index) =>
            val Value(term) = field.kind: @unchecked
            val tpe = TypeRepr.of[JsonRW].appliedTo(field.tpe)
            val symbol = Symbol.newVal(owner, s"fieldCodec$index", tpe, Flags.Lazy, Symbol.noSymbol)
            (ValDef(symbol, Some(term.changeOwner(symbol))), field.path -> (Ref(symbol): Term))
          }.unzip
          val map = refs.toMap
          (defs, CodecSource.Vals(map))
        } else {
          val arrayType = TypeRepr.of[Array[JsonRW[Any]]]
          val symbol = Symbol.newVal(owner, "fieldCodecs", arrayType, Flags.Lazy, Symbol.noSymbol)
          val elements = fields.map { field =>
            val Value(term) = field.kind: @unchecked
            '{ ${ term.asExprOf[JsonRW[?]] }.asInstanceOf[JsonRW[Any]] }
          }
          val array = '{ Array[JsonRW[Any]](${ Varargs(elements) }*) }.asTerm
          (
            List(ValDef(symbol, Some(array.changeOwner(symbol)))),
            CodecSource.Array(Ref(symbol).asExprOf[Array[JsonRW[Any]]])
          )
        }
      val all = codecSource
      val codec =
        if otherFields.isEmpty then makeCodec(all, None)
        else {
          val keys = tag.map(_._1).toList ::: fields.flatMap(_.keys)
          val names = Expr.ofSeq(keys.map(Expr(_)))
          '{
            val reserved = Set.from($names)
            ${ makeCodec(all, Some('reserved)) }
          }
        }
      Block(definitions, codec.asTerm).asExprOf[JsonRW[A]]
    }

    enum CodecSource {
      case Vals(codecs: Map[List[Symbol], Term])
      case Array(all: Expr[scala.Array[JsonRW[Any]]])
    }

    // Field codecs: the lazy vals themselves, or reads from a local copy of the lazy array, taken
    // once per decode/encode call.
    def withFieldCodecs[T: Type](source: CodecSource)(body: Quotes ?=> Map[List[Symbol], Term] => Expr[T])(using
        Quotes
    ): Expr[T] = source match {
      case CodecSource.Vals(codecs) => body(codecs)
      case CodecSource.Array(all)   =>
        '{
          val codecs = $all
          ${
            body(fields.zipWithIndex.map { (field, index) =>
              field.tpe.asType match {
                case '[f] => field.path -> '{ codecs(${ Expr(index) }).asInstanceOf[JsonRW[f]] }.asTerm
              }
            }.toMap)
          }
        }
    }

    def makeCodec(source: CodecSource, reserved: Option[Expr[Set[String]]])(using Quotes): Expr[JsonRW[A]] =
      '{
        new ProductCodec[A](
          (in, ctx) =>
            ${
              withFieldCodecs[A](source) { codecs =>
                '{ TupsonReader.readObject[A](in, ctx) { ${ decodeFields(codecs, 'in, 'ctx) } } }
              }
            },
          (value, out, state) =>
            ${ withFieldCodecs[Unit](source)(codecs => writeObject(codecs, reserved, 'value, 'out, 'state)) }
        )
      }

    def decodeFields(
        codecs: Map[List[Symbol], Term],
        in: Expr[JsonReader],
        ctx: Expr[DecodeContext]
    )(using Quotes): Expr[A] = {
      val owner = currentOwner
      val (definitions, slots) =
        if !wide then
          fields.zipWithIndex.map { (field, index) =>
            field.tpe.asType match {
              case '[f] =>
                val value = Symbol.newVal(owner, s"value$index", field.tpe, Flags.Mutable, Symbol.noSymbol)
                val seen = Symbol.newVal(owner, s"seen$index", TypeRepr.of[Boolean], Flags.Mutable, Symbol.noSymbol)
                val definitions = List(
                  ValDef(value, Some('{ null.asInstanceOf[f] }.asTerm)),
                  ValDef(seen, Some(Expr(false).asTerm))
                )
                (definitions, field.path -> (LocalSlot(value, seen): Slot))
            }
          }.unzip
        else {
          // Wide products: a local per value and flag keeps them all live across every call in the decoder,
          // and the JIT gives up compiling it (C1 runs out of virtual registers, C2 of stack slots).
          val values = Symbol.newVal(owner, "values", TypeRepr.of[Array[Any]], Flags.EmptyFlags, Symbol.noSymbol)
          val bits = Symbol.newVal(owner, "seenBits", TypeRepr.of[Array[Long]], Flags.EmptyFlags, Symbol.noSymbol)
          val definitions = List(
            ValDef(values, Some('{ new Array[Any](${ Expr(fields.size) }) }.asTerm)),
            ValDef(bits, Some('{ new Array[Long](${ Expr((fields.size + 63) / 64) }) }.asTerm))
          )
          val slots = fields.zipWithIndex.map { (field, index) =>
            field.path -> (ArraySlot(values, bits, index, field.tpe): Slot)
          }
          (List(definitions), slots)
        }
      val slotMap = slots.toMap
      val body =
        if otherFields.isEmpty then readProduct(slotMap, codecs, None, in, ctx)
        else
          '{
            val extra = new ExtraFields
            ${ readProduct(slotMap, codecs, Some('extra), in, ctx) }
          }
      Block(definitions.flatten, body.asTerm).asExprOf[A]
    }

    def readProduct(
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        extra: Option[Expr[ExtraFields]],
        in: Expr[JsonReader],
        ctx: Expr[DecodeContext]
    )(using Quotes): Expr[A] = {
      def readMembers(seenTag: Option[Expr[Boolean]])(using Quotes): Expr[Unit] =
        def dispatch(inputKey: Either[Expr[Int], Expr[String]], unknown: Expr[Unit])(using Quotes): Expr[Unit] =
          (tag, seenTag) match {
            case (Some((name, _)), Some(seen)) =>
              val key = Expr(name)
              val markSeen = Assign(seen.asTerm, Expr(true).asTerm).asExprOf[Unit]
              val matchesTag = keyMatches(in, inputKey, key)
              '{
                if $matchesTag then {
                  if $seen then $ctx.duplicateKey($key)
                  $markSeen
                  TupsonReader.skipValue($in)
                } else ${ readField(slots, codecs, in, ctx, inputKey, unknown) }
              }
            case _ => readField(slots, codecs, in, ctx, inputKey, unknown)
          }

        extra match {
          case None =>
            '{
              TupsonReader.readObjectFields($in) { length =>
                ${ dispatch(Left('length), '{ TupsonReader.skipValue($in) }) }
              }
            }
          case Some(rest) =>
            '{
              TupsonReader.readObjectMembers($in)($in.readKeyAsString()) { name =>
                ${ dispatch(Right('name), '{ $rest.read(name, $in, $ctx) }) }
              }
            }
        }

      val members =
        if tag.isEmpty then readMembers(None)
        else
          '{
            var seenTag = false
            ${ readMembers(Some('seenTag)) }
          }
      '{
        val before = $ctx.errorCount
        $members
        ${ singleton.getOrElse(construct(resolveProduct[A](product, slots, codecs, extra, ctx, 'before))) }
      }
    }

    // Wide products construct in a method of its own: C2 won't compile a method calling a constructor with more
    // than about 50 arguments, so the whole decoder would stay at C1.
    def construct(product: Expr[A])(using Quotes): Expr[A] =
      if !wide then product
      else {
        val symbol = Symbol.newMethod(currentOwner, "construct", MethodType(Nil)(_ => Nil, _ => TypeRepr.of[A]))
        val definition = DefDef(symbol, _ => Some(product.asTerm.changeOwner(symbol)))
        Block(List(definition), Apply(Ref(symbol), Nil)).asExprOf[A]
      }

    def keyMatches(in: Expr[JsonReader], inputKey: Either[Expr[Int], Expr[String]], key: Expr[String])(using
        Quotes
    ): Expr[Boolean] =
      inputKey match {
        case Left(length) => '{ $in.isCharBufEqualsTo($length, $key) }
        case Right(name)  => '{ $name == $key }
      }

    def readField(
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        in: Expr[JsonReader],
        ctx: Expr[DecodeContext],
        inputKey: Either[Expr[Int], Expr[String]],
        unknown: Expr[Unit]
    )(using Quotes): Expr[Unit] =
      if !wide then matchFields(fields, slots, codecs, in, ctx, inputKey, unknown)
      else {
        // One helper method per group of fields, each returning whether the key was one of its fields: HotSpot
        // never compiles a method over 8000 bytes of bytecode, so one method for every field would run interpreted.
        val owner = currentOwner
        val keyType = inputKey match {
          case Left(_)  => TypeRepr.of[Int]
          case Right(_) => TypeRepr.of[String]
        }
        val helpers = fields.grouped(fieldsPerMethod).toList.zipWithIndex.map { (group, index) =>
          val tpe =
            MethodType(List("key", "hash"))(_ => List(keyType, TypeRepr.of[Int]), _ => TypeRepr.of[Boolean])
          val symbol = Symbol.newMethod(owner, s"readFields$index", tpe)
          val definition = DefDef(
            symbol,
            {
              case List(List(key: Term, hash: Term)) =>
                val groupKey = inputKey match {
                  case Left(_)  => Left(key.asExprOf[Int])
                  case Right(_) => Right(key.asExprOf[String])
                }
                val read = matchFieldsByHash(group, slots, codecs, in, ctx, groupKey, hash.asExprOf[Int])
                Some(read.asTerm.changeOwner(symbol))
              case _ => None
            }
          )
          (definition, symbol)
        }
        val (argument, hash) = inputKey match {
          case Left(length) => (length.asTerm, '{ $in.charBufToHashCode($length) })
          case Right(name)  => (name.asTerm, '{ $name.hashCode })
        }
        '{
          val keyHash = $hash
          ${
            val calls =
              helpers.map((_, symbol) => Apply(Ref(symbol), List(argument, 'keyHash.asTerm)).asExprOf[Boolean])
            val matched = calls.reduce((left, right) => '{ $left || $right })
            Block(helpers.map(_._1), '{ if ! $matched then $unknown }.asTerm).asExprOf[Unit]
          }
        }
      }

    def matchFields(
        fields: List[Field],
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        in: Expr[JsonReader],
        ctx: Expr[DecodeContext],
        inputKey: Either[Expr[Int], Expr[String]],
        unknown: Expr[Unit]
    )(using Quotes): Expr[Unit] = {
      // A flat guarded match instead of a nested if/else chain, so wide products stay shallow.
      val cases = fields.flatMap { field =>
        field.keys.map { key =>
          val read = readOneField(field, key, slots, codecs, in, ctx)
          CaseDef(Wildcard(), Some(keyMatches(in, inputKey, Expr(key)).asTerm), read.asTerm)
        }
      }
      if cases.isEmpty then unknown
      else Match(Literal(UnitConstant()), cases :+ CaseDef(Wildcard(), None, unknown.asTerm)).asExprOf[Unit]
    }

    // For wide products: a switch on the key's hash, then one comparison per field with that hash, so finding a
    // field doesn't take a comparison per field. Returns whether the key was one of `fields`.
    def matchFieldsByHash(
        fields: List[Field],
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        in: Expr[JsonReader],
        ctx: Expr[DecodeContext],
        inputKey: Either[Expr[Int], Expr[String]],
        hash: Expr[Int]
    )(using Quotes): Expr[Boolean] = {
      val keyed = fields.flatMap(field => field.keys.map(key => (key = key, field = field)))
      val cases = keyed.groupBy(_.key.hashCode).toList.sortBy(_._1).map { (code, sameHash) =>
        val body = sameHash.foldRight('{ false }) { (keyed, otherwise) =>
          val read = readOneField(keyed.field, keyed.key, slots, codecs, in, ctx)
          '{
            if ${ keyMatches(in, inputKey, Expr(keyed.key)) } then { $read; true }
            else $otherwise
          }
        }
        CaseDef(Literal(IntConstant(code)), None, body.asTerm)
      }
      Match(hash.asTerm, cases :+ CaseDef(Wildcard(), None, Literal(BooleanConstant(false)))).asExprOf[Boolean]
    }

    /** Reads `field` from the JSON key `jsonKey`, its name or one of its aliases: errors are reported at that key. */
    def readOneField(
        field: Field,
        jsonKey: String,
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        in: Expr[JsonReader],
        ctx: Expr[DecodeContext]
    )(using Quotes): Expr[Unit] =
      field.tpe.asType match {
        case '[f] =>
          val slot = slots(field.path)
          val key = Expr(jsonKey)
          val codec = codecs(field.path).asExprOf[JsonRW[f]]
          val seen = slot.seen.asExprOf[Boolean]
          // The decode call stays in the generated code: one call site per field keeps the
          // JIT's type profile monomorphic, so the field codec can be inlined.
          val read = '{ $codec.decode($in, $ctx) }
          val assign = slot.assign(read.asTerm).asExprOf[Unit]
          val markSeen = slot.markSeen.asExprOf[Unit]
          '{
            if JsonRWProduct.enterField($in, $ctx, $key, $seen) then {
              $assign
              $ctx.exitField()
            }
            $markSeen
          }
      }

    def resolveProduct[P: Type](
        product: Product,
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        extra: Option[Expr[ExtraFields]],
        ctx: Expr[DecodeContext],
        before: Expr[Int]
    )(using Quotes): Expr[P] = {
      val owner = currentOwner
      val (definitions, arguments) = product.fields.zipWithIndex.map { (field, index) =>
        field.tpe.asType match {
          case '[f] =>
            val argument = resolveField[f](field, slots, codecs, extra, ctx, before).asTerm
            val symbol = Symbol.newVal(owner, s"argument$index", field.tpe, Flags.EmptyFlags, Symbol.noSymbol)
            (ValDef(symbol, Some(argument.changeOwner(symbol))), Ref(symbol): Term)
        }
      }.unzip
      val method = applyTypeArguments(Select(New(TypeTree.of[P]), product.constructor), product.tpe)
      val construct = Apply(method, arguments).asExprOf[P]
      val result = '{ if $ctx.errorCount == $before then $construct else null.asInstanceOf[P] }
      Block(definitions, result.asTerm).asExprOf[P]
    }

    def resolveField[F: Type](
        field: Field,
        slots: Map[List[Symbol], Slot],
        codecs: Map[List[Symbol], Term],
        extra: Option[Expr[ExtraFields]],
        ctx: Expr[DecodeContext],
        before: Expr[Int]
    )(using Quotes): Expr[F] = field.kind match {
      case Value(_) =>
        val slot = slots(field.path)
        val seen = slot.seen.asExprOf[Boolean]
        val value = slot.value.asExprOf[F]
        field.default match {
          case Some(default) =>
            val missing = default.asExprOf[F]
            '{ if ! $seen && ! $ctx.errorLimitReached then $missing else $value }
          case None =>
            val codec = codecs(field.path).asExprOf[JsonRW[F]]
            val key = Expr(field.name)
            '{ if $seen then $value else JsonRWProduct.missingField[F]($ctx, $key, $codec) }
        }

      case Flatten(nested) =>
        val read = resolveProduct[F](nested, slots, codecs, extra, ctx, before)
        field.default match {
          case None          => read
          case Some(default) =>
            // One flat assignment per flattened leaf: a nested `||` chain would grow as deep as
            // the flattened product is wide and overflow the compiler's stack.
            val present =
              Symbol.newVal(currentOwner, "flattenedPresent", TypeRepr.of[Boolean], Flags.Mutable, Symbol.noSymbol)
            val presentRef = Ref(present).asExprOf[Boolean]
            val updates = wireFields(nested).map { leaf =>
              val leafSeen = slots(leaf.path).seen.asExprOf[Boolean]
              Assign(Ref(present), '{ $presentRef || $leafSeen }.asTerm)
            }
            val seen = Block(ValDef(present, Some(Expr(false).asTerm)) :: updates, Ref(present)).asExprOf[Boolean]
            val fallback = default.asExprOf[F]
            '{ if $ctx.errorLimitReached then null.asInstanceOf[F] else if $seen then $read else $fallback }
        }

      case Other =>
        val rest = extra.get
        val captured = '{ $rest.result() }.asTerm.asExprOf[F]
        field.default match {
          case None          => captured
          case Some(default) =>
            val fallback = default.asExprOf[F]
            '{ if $ctx.errorLimitReached then null.asInstanceOf[F] else if $rest.isEmpty then $fallback else $captured }
        }
    }

    def writeObject(
        codecs: Map[List[Symbol], Term],
        reserved: Option[Expr[Set[String]]],
        value: Expr[A],
        out: Expr[JsonWriter],
        state: Expr[EncodeState]
    )(using Quotes): Expr[Unit] = reserved match {
      case None =>
        '{
          val children = $state.nested
          $out.writeObjectStart()
          if $state.sort then ${ writeFields(codecs, value, out, 'children, sorted = true, None) }
          else ${ writeFields(codecs, value, out, 'children, sorted = false, None) }
          $out.writeObjectEnd()
        }
      case Some(keys) =>
        val member = Select(value.asTerm, otherFields.head.path.last).asExprOf[Map[String, Json]]
        '{
          val children = $state.nested
          val extra = new ExtraWriter($member, $keys, $out, children)
          $out.writeObjectStart()
          if $state.sort then ${ writeFields(codecs, value, out, 'children, sorted = true, Some('extra)) }
          else ${ writeFields(codecs, value, out, 'children, sorted = false, None) }
          extra.writeRemaining()
          $out.writeObjectEnd()
        }
    }

    def writeFields(
        codecs: Map[List[Symbol], Term],
        value: Expr[A],
        out: Expr[JsonWriter],
        children: Expr[EncodeState],
        sorted: Boolean,
        extra: Option[Expr[ExtraWriter]]
    )(using Quotes): Expr[Unit] = {
      val writes = fields.map { field =>
        field.tpe.asType match {
          case '[f] =>
            val key = Expr(field.name)
            val codec = codecs(field.path).asExprOf[JsonRW[f]]
            val member = field.path.foldLeft(value.asTerm)(Select(_, _)).asExprOf[f]
            // dropNone leaves a None out only if a missing key reads back as None: through the field's default, or
            // without one, the codec's.
            val missingIsNone: Expr[Boolean] =
              if field.inDefaultedFlatten then '{ false }
              else
                field.default match {
                  case Some(default) => '{ $codec.isNone(${ default.asExprOf[f] }) }
                  case None          => '{ $codec.default.exists($codec.isNone) }
                }
            // Inline, so each field has its own call sites for the JIT to profile and inline.
            val write = '{
              val fieldCodec = $codec
              val fieldValue = $member
              if fieldCodec.shouldWriteField(fieldValue) &&
                !($children.dropNone && fieldCodec.isNone(fieldValue) && $missingIsNone)
              then {
                $out.writeKey($key)
                fieldCodec.encode(fieldValue, $out, $children)
              }
            }
            field.name -> write
        }
      }
      val discriminator = tag.map { (name, label) =>
        val key = Expr(name)
        val value = Expr(label)
        name -> '{
          $out.writeKey($key)
          $out.writeVal($value)
        }
      }
      // The discriminator always comes first, also in sorted output: readers that need it first (streaming ones,
      // jsoniter-scala's by default) can read anything Tupson writes. Sorting orders the keys after it.
      val (first, rest) = (if sorted then writes.sortBy(_._1) else writes).partition(w => firstField.contains(w._1))
      val ordered = discriminator.toList ::: first ::: rest
      def output(members: List[(String, Expr[Unit])]): Expr[Unit] =
        Expr.block(
          members.flatMap { (name, write) =>
            // @other keys go in sorted order between the fields, never before the discriminator.
            val isTag = discriminator.exists(_._1 == name) || firstField.contains(name)
            extra.toList.filterNot(_ => isTag).map(rest => '{ $rest.writeBefore(${ Expr(name) }) }) :+ write
          },
          '{ () }
        )
      if !wide then output(ordered)
      else {
        // One helper method per group of fields, like readField: one method for every field would run interpreted.
        val owner = currentOwner
        val helpers = ordered.grouped(fieldsPerMethod).toList.zipWithIndex.map { (group, index) =>
          val symbol = Symbol.newMethod(owner, s"writeFields$index", MethodType(Nil)(_ => Nil, _ => TypeRepr.of[Unit]))
          DefDef(symbol, _ => Some(output(group).asTerm.changeOwner(symbol)))
        }
        val calls = helpers.map(helper => Apply(Ref(helper.symbol), Nil))
        Block(helpers ::: calls, Literal(UnitConstant())).asExprOf[Unit]
      }
    }

    cacheCodecs
  }

  /** Products up to this many fields keep each field codec in its own lazy val and decode into local variables, the
    * fastest code for them. Wider ones keep codecs in one lazy array, decode into arrays (see ArraySlot) and split
    * reading and writing into helper methods: HotSpot won't JIT-compile a method with a parameter per captured codec, a
    * live local per field, a call with more than ~50 arguments, or more than 8000 bytes of bytecode, and runs it
    * interpreted, 10-20x slower. Past 12 fields the split code was faster in benchmarks, reading and writing.
    */
  private[tupson] final val maxLocalSlots = 12

  /** Fields per helper method when reading or writing wide products. */
  private[tupson] final val fieldsPerMethod = 32

  // Per-field steps called from generated code. Keeping them out of line keeps the generated
  // decode method small: inlining them, with a try/finally per field, hit the JVM's 64KB method
  // limit at ~170 fields. Calls to field codecs stay in the generated code, see readField.

  /** Checks for a duplicate key, then either skips the value (error limit reached) and returns false, or enters the
    * field's path and returns true; the caller decodes and calls exitField.
    */
  def enterField(in: JsonReader, ctx: DecodeContext, key: String, seen: Boolean): Boolean = {
    if seen then ctx.duplicateKey(key)
    if ctx.errorLimitReached then {
      TupsonReader.skipValue(in)
      false
    } else {
      ctx.enterField(key)
      true
    }
  }

  def missingField[F](ctx: DecodeContext, key: String, codec: JsonRW[F]): F =
    if ctx.errorLimitReached then null.asInstanceOf[F]
    else
      codec.default match {
        case Some(default) => default
        case None          =>
          ctx.withField(key)(ctx.fail("missing"))
          null.asInstanceOf[F]
      }

  // EncodeState is an Int, so it stays primitive across the generated writer call.
  trait ProductWriter[A] {
    def write(value: A, out: JsonWriter, state: EncodeState): Unit
  }

  final class ProductCodec[A](
      read: (JsonReader, DecodeContext) => A,
      writer: ProductWriter[A]
  ) extends JsonRW[A] {
    override private[tupson] def kinds: Int = JsonKinds.Object
    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A = read(in, ctx)
    private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit = writer.write(value, out, state)
  }

  final class ExtraFields {
    private val fields = mutable.LinkedHashMap.empty[String, Json]

    def isEmpty: Boolean = fields.isEmpty

    def read(key: String, in: JsonReader, ctx: DecodeContext): Unit = {
      if fields.contains(key) then ctx.duplicateKey(key)
      val value = if ctx.errorLimitReached then {
        TupsonReader.skipValue(in)
        Json.Null
      } else ctx.withField(key)(JsonRW[Json].decode(in, ctx))
      fields.update(key, value)
    }

    def result(): Map[String, Json] = VectorMap.from(fields)
  }

  final class ExtraWriter(
      fields: Map[String, Json],
      reserved: Set[String],
      out: JsonWriter,
      state: EncodeState
  ) {
    private val entries = {
      fields.keysIterator.foreach { key =>
        if reserved.contains(key) then throw TupsonException(s"@other field conflicts with JSON key '$key'")
      }
      val ordered = if state.sort then fields.toVector.sortBy(_._1).iterator else fields.iterator
      ordered.buffered
    }

    def writeBefore(key: String): Unit =
      while entries.hasNext && entries.head._1.compareTo(key) < 0 do writeNext()

    def writeRemaining(): Unit =
      while entries.hasNext do writeNext()

    private def writeNext(): Unit = {
      val (key, value) = entries.next()
      out.writeKey(key)
      JsonRW[Json].encode(value, out, state)
    }
  }
}
