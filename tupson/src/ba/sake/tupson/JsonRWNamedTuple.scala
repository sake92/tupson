package ba.sake.tupson

import scala.NamedTuple.{AnyNamedTuple, DropNames, Names}
import scala.compiletime.{constValueTuple, summonAll}
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.{EncodeState, nested, sort}

private[tupson] object JsonRWNamedTuple {
  inline def derived[A <: AnyNamedTuple]: JsonRW[A] = {
    val names = constValueTuple[Names[A]].productIterator.map(_.asInstanceOf[String]).toArray
    val codecs = summonAll[Tuple.Map[DropNames[A], JsonRW]].productIterator
      .map(_.asInstanceOf[JsonRW[Any]])
      .toArray
    new NamedTupleCodec[A](names, codecs)
  }

  final class NamedTupleCodec[A <: AnyNamedTuple](
      names: Array[String],
      codecs: Array[JsonRW[Any]]
  ) extends JsonRW[A] {
    override private[tupson] def kinds: Int = JsonKinds.Object
    private val fieldOrder = names.indices.toArray
    private val sortedFieldOrder = fieldOrder.sortBy(names(_))
    // dropNone leaves a None out only if a missing key reads back as None, through the codec's default.
    private val missingIsNone = codecs.map(codec => codec.default.exists(codec.isNone))

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): A =
      TupsonReader.readToken(in, ctx, "Object", null.asInstanceOf[A])(_ == '{') {
        in.nextToken()
        val values = new Array[Any](names.length)
        val seen = new Array[Boolean](names.length)
        val before = ctx.errorCount
        TupsonReader.readObjectFields(in) { length =>
          var index = 0
          while index < names.length && !in.isCharBufEqualsTo(length, names(index)) do index = index + 1
          if index == names.length then TupsonReader.skipValue(in)
          else {
            val name = names(index)
            if seen(index) then ctx.duplicateKey(name)
            seen(index) = true
            if ctx.errorLimitReached then TupsonReader.skipValue(in)
            else values(index) = ctx.withField(name)(codecs(index).decode(in, ctx))
          }
        }
        var index = 0
        while index < names.length && !ctx.errorLimitReached do {
          if !seen(index) then values(index) = JsonRWProduct.missingField(ctx, names(index), codecs(index))
          index = index + 1
        }
        if ctx.errorCount == before then Tuple.fromArray(values).asInstanceOf[A]
        else null.asInstanceOf[A]
      }

    private[tupson] def encode(value: A, out: JsonWriter, state: EncodeState): Unit = {
      val tuple = value.asInstanceOf[Tuple]
      val order = if state.sort then sortedFieldOrder else fieldOrder
      val children = state.nested
      out.writeObjectStart()
      var position = 0
      while position < order.length do {
        val index = order(position)
        val codec = codecs(index)
        val fieldValue = tuple.productElement(index)
        if codec.shouldWriteField(fieldValue) &&
          !(children.dropNone && missingIsNone(index) && codec.isNone(fieldValue))
        then {
          out.writeKey(names(index))
          codec.encode(fieldValue, out, children)
        }
        position = position + 1
      }
      out.writeObjectEnd()
    }
  }
}
