package ba.sake.tupson

import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonWriter}
import TupsonReader.DecodeContext
import TupsonWriter.EncodeState

/** A field update. Use Patch[Option[A]] for nullable fields. */
enum Patch[+A] {
  case Keep
  case Set(value: A)

  /** `Some(value)` for `Set(value)`, `None` for `Keep`. */
  def toOption: Option[A] = this match {
    case Set(value) => Some(value)
    case Keep       => None
  }

  /** The new value if set, otherwise `default`, typically the current value. */
  def getOrElse[B >: A](default: => B): B = this match {
    case Set(value) => value
    case Keep       => default
  }

  /** Transforms the new value if set; `Keep` stays `Keep`. */
  def map[B](f: A => B): Patch[B] = this match {
    case Set(value) => Set(f(value))
    case Keep       => Keep
  }
}

object Patch {

  /** Shorthand for `Patch.Set(value)`. */
  def apply[A](value: A): Patch[A] = Set(value)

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
