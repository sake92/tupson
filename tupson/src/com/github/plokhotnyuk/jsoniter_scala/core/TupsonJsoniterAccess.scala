package com.github.plokhotnyuk.jsoniter_scala.core

import java.io.OutputStream

/** Tupson internals. Not part of Tupson's or jsoniter's public API.
  *
  * Lives in jsoniter's package because `JsonWriter`'s constructor is package-private, and jsoniter has no public way
  * to stream through a caller-owned buffer.
  */
object TupsonJsoniterAccess {

  /** Like `writeToStreamReentrant`, but streams through `buf` instead of allocating one. The writer flushes to `out`
    * whenever `buf` fills, and never replaces `buf` itself, so the caller can reuse it once this returns.
    */
  def writeToStream[A](codec: JsonValueCodec[A], x: A, out: OutputStream, buf: Array[Byte], config: WriterConfig)
      : Unit =
    new JsonWriter(buf = buf, limit = buf.length).withoutBufReallocation().write(codec, x, out, config)
}
