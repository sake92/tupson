package ba.sake.tupson

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

/** A field update. Use Patch[Option[A]] for nullable fields. */
enum Patch[+A] {
  case Keep
  case Set(value: A)
}

object Patch {
  given [A](using element: JsonRW[A]): JsonRW[Patch[A]] with {
    override private[tupson] def default: Option[Patch[A]] = Some(Keep)
    override private[tupson] def shouldWriteField(value: Patch[A]): Boolean = value != Keep
    override private[tupson] def kinds: Int = element.kinds

    private[tupson] def decode(in: JsonReader, ctx: DecodeContext): Patch[A] =
      ctx.ifValid(element.decode(in, ctx))(Set(_))(Keep)

    private[tupson] def encode(value: Patch[A], out: JsonWriter, state: EncodeState): Unit =
      value match {
        case Set(item) => element.encode(item, out, state)
        case Keep      => throw TupsonException("Patch.Keep can only be written as an object field")
      }
  }
}
