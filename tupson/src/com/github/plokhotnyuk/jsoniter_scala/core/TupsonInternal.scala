package com.github.plokhotnyuk.jsoniter_scala.core

import java.io.InputStream

/** Tupson internals. Not part of Tupson's or jsoniter-scala's public API.
  *
  * jsoniter-scala only exposes stream readers that live for one call. A pull iterator needs a reader that stays
  * attached to its stream between `next()` calls, so this bridge reaches the package-private constructor and the two
  * whitespace helpers. Everything else the iterator does goes through `JsonReader`'s public methods.
  */
object TupsonInternal {
  def streamReader(in: InputStream, config: ReaderConfig): JsonReader =
    new JsonReader(
      buf = new Array[Byte](config.preferredBufSize),
      charBuf = new Array[Char](config.preferredCharBufSize),
      in = in,
      config = config
    )

  /** Skips whitespace; returns `true` if non-whitespace input remains. */
  def skipWhitespaces(reader: JsonReader): Boolean = reader.skipWhitespaces()

  def endOfInputOrError(reader: JsonReader): Unit = reader.endOfInputOrError()
}
