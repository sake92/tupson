package ba.sake.tupson

import java.io.OutputStream
import com.github.plokhotnyuk.jsoniter_scala.core.*

/** A jsoniter codec used only for writing. */
private[tupson] abstract class WriteOnlyCodec[A] extends JsonValueCodec[A] {
  final def nullValue: A = null.asInstanceOf[A]

  final def decodeValue(in: JsonReader, default: A): A =
    throw new UnsupportedOperationException("write adapter")
}

private[tupson] final class TupsonWriter[A](codec: JsonRW[A], state: TupsonWriter.EncodeState)
    extends WriteOnlyCodec[A] {
  def render(value: A, spaces: Int): String =
    TupsonWriter.writing(writeToStringReentrant(value, config(spaces))(using this))

  def write(value: A, out: OutputStream, spaces: Int): Unit = {
    TupsonWriter.writeToStream(value, out, TupsonWriter.streamConfig(spaces))(using this)
    out.flush()
  }

  def encodeValue(value: A, out: JsonWriter): Unit = codec.encode(value, out, state)

  private def config(spaces: Int): WriterConfig =
    if spaces <= 0 then WriterConfig else WriterConfig.withIndentionStep(spaces)
}

private[tupson] object TupsonWriter {

  /** What a codec needs while writing: the sort flag (bit 0), the dropNone flag (bit 1) and the nesting depth (the bits
    * above them), packed in an Int so it stays primitive through the generated writers. A container passes `nested` to
    * its children.
    */
  opaque type EncodeState = Int

  object EncodeState {
    inline def apply(sort: Boolean, dropNone: Boolean = false): EncodeState =
      (if sort then 1 else 0) | (if dropNone then 2 else 0)
  }

  // A container opened at this state would put its children past TupsonReader.maxDepth.
  private final val tooDeepState = TupsonReader.maxDepth << 2

  extension (state: EncodeState) {
    inline def sort: Boolean = (state & 1) != 0

    /** Whether case class fields that are None, and would read back as None when missing, are left out. */
    inline def dropNone: Boolean = (state & 2) != 0

    /** The state for a container's children; fails past the nesting depth Tupson can read back. */
    inline def nested: EncodeState = if state >= tooDeepState then nestingTooDeep() else state + 4
  }

  def nestingTooDeep(): Nothing =
    throw TupsonException(s"Cannot write JSON nested deeper than ${TupsonReader.maxDepth} levels")

  // A stream writer flushes to the stream whenever its buffer fills, so the buffer bounds memory, not output size.
  // jsoniter's 32 KiB default, allocated per call, made small responses ~9x slower; 1 KiB matched the cached writer.
  private val streamBufSize = 1024
  private val baseStreamConfig = WriterConfig.withPreferredBufSize(streamBufSize)

  // One stream buffer per thread, so top-level writes don't allocate one each. `busy` is set while a write is in
  // progress: a codec that writes JSON to a stream from inside `encode` gets a fresh buffer instead of this one.
  private final class StreamBuffer {
    val bytes = new Array[Byte](streamBufSize)
    var busy = false
  }

  private val streamBuffers = new ThreadLocal[StreamBuffer] {
    override def initialValue(): StreamBuffer = new StreamBuffer
  }

  /** Runs `write` with this thread's stream buffer, or with a fresh one if that buffer is already in use. */
  private inline def withStreamBuffer(inline write: Array[Byte] => Unit): Unit = {
    val buffer = streamBuffers.get()
    if buffer.busy then write(new Array[Byte](streamBufSize))
    else {
      buffer.busy = true
      try write(buffer.bytes)
      finally buffer.busy = false
    }
  }

  /** jsoniter rejects values JSON can't represent (NaN, infinities, unpaired surrogates); report them as Tupson errors.
    */
  inline def writing[T](inline write: T): T =
    try write
    catch {
      case e: JsonWriterException => throw writeError(e)
    }

  def writeError(cause: JsonWriterException): TupsonException =
    TupsonException(s"Cannot write JSON: ${cause.getMessage}", cause)

  private def writeToStream[A](value: A, out: OutputStream, config: WriterConfig)(using
      codec: JsonValueCodec[A]
  ): Unit =
    writing(withStreamBuffer(TupsonJsoniterAccess.writeToStream(codec, value, out, _, config)))

  private def streamConfig(spaces: Int): WriterConfig =
    if spaces <= 0 then baseStreamConfig else baseStreamConfig.withIndentionStep(spaces)

  def writeArray[A](values: Iterator[A], out: JsonWriter, state: EncodeState, element: JsonRW[A]): Unit = {
    val children = state.nested
    out.writeArrayStart()
    while values.hasNext do element.encode(values.next(), out, children)
    out.writeArrayEnd()
  }

  /** Writes `fields` as a JSON object, in key order when `sort` is set, otherwise in iteration order. */
  def writeObject[A](fields: Map[String, A], out: JsonWriter, state: EncodeState, element: JsonRW[A]): Unit = {
    val children = state.nested
    out.writeObjectStart()
    if state.sort then {
      val keys = fields.keysIterator.toArray.sorted
      var index = 0
      while index < keys.length do {
        val key = keys(index)
        out.writeKey(key)
        element.encode(fields(key), out, children)
        index = index + 1
      }
    } else {
      val entries = fields.iterator
      while entries.hasNext do {
        val (key, value) = entries.next()
        out.writeKey(key)
        element.encode(value, out, children)
      }
    }
    out.writeObjectEnd()
  }

  /** One writer for the whole array: output goes out in buffer-sized chunks and is flushed once. */
  def writeArrayStream[A](
      values: IterableOnce[A],
      out: OutputStream,
      spaces: Int,
      sort: Boolean,
      dropNone: Boolean,
      element: JsonRW[A]
  ): Unit = {
    val codec = new WriteOnlyCodec[Iterator[A]] {
      def encodeValue(values: Iterator[A], out: JsonWriter): Unit =
        writeArray(values, out, EncodeState(sort, dropNone), element)
    }
    writeToStream(values.iterator, out, streamConfig(spaces))(using codec)
    out.flush()
  }

  /** NDJSON. A single jsoniter writer would put commas between top-level values, so each value gets its own writer pass
    * through the shared stream buffer, followed by a newline. The stream is flushed once at the end.
    */
  def writeLines[A](
      values: IterableOnce[A],
      out: OutputStream,
      sort: Boolean,
      dropNone: Boolean,
      element: JsonRW[A]
  ): Unit = {
    val codec = new TupsonWriter(element, EncodeState(sort, dropNone))
    val it = values.iterator
    writing(withStreamBuffer { buf =>
      while it.hasNext do {
        TupsonJsoniterAccess.writeToStream(codec, it.next(), out, buf, baseStreamConfig)
        out.write('\n')
      }
    })
    out.flush()
  }
}
