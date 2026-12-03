package com.github.plokhotnyuk.jsoniter_scala.core

import java.io.{InputStream, OutputStream}

/** Tupson internals. Not part of Tupson's or jsoniter's public API.
  *
  * Lives in jsoniter's package to reach members that are package-private there: the `JsonReader` and `JsonWriter`
  * constructors and two reader whitespace helpers. Everything else Tupson does goes through jsoniter's public API.
  */
object TupsonJsoniterAccess {

  /** A reader that stays attached to `in` between calls. jsoniter only exposes stream readers that live for one call,
    * which a pull iterator can't use.
    */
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

  /** Like `writeToStreamReentrant`, but streams through `buf` instead of allocating one. The writer flushes to `out`
    * whenever `buf` fills, and never replaces `buf` itself, so the caller can reuse it once this returns.
    */
  def writeToStream[A](
      codec: JsonValueCodec[A],
      x: A,
      out: OutputStream,
      buf: Array[Byte],
      config: WriterConfig
  ): Unit =
    new JsonWriter(buf = buf, limit = buf.length).withoutBufReallocation().write(codec, x, out, config)
}
