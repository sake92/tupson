package ba.sake.tupson

import java.io.OutputStream
import com.github.plokhotnyuk.jsoniter_scala.core.*

/** A jsoniter codec used only for writing. */
private[tupson] abstract class WriteOnlyCodec[A] extends JsonValueCodec[A] {
  final def nullValue: A = null.asInstanceOf[A]

  final def decodeValue(in: JsonReader, default: A): A =
    throw new UnsupportedOperationException("write adapter")
}

private[tupson] final class TupsonWriter[A](codec: JsonRW[A], sort: Boolean) extends WriteOnlyCodec[A] {
  def render(value: A, spaces: Int): String =
    writeToStringReentrant(value, config(spaces))(using this)

  def write(value: A, out: OutputStream, spaces: Int): Unit = {
    TupsonWriter.writeToStream(value, out, TupsonWriter.streamConfig(spaces))(using this)
    out.flush()
  }

  def encodeValue(value: A, out: JsonWriter): Unit = codec.encode(value, out, sort)

  private def config(spaces: Int): WriterConfig =
    if spaces <= 0 then WriterConfig else WriterConfig.withIndentionStep(spaces)
}

private[tupson] object TupsonWriter {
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

  private def writeToStream[A](value: A, out: OutputStream, config: WriterConfig)(using codec: JsonValueCodec[A])
      : Unit = {
    val buffer = streamBuffers.get()
    if buffer.busy then writeToStreamReentrant(value, out, config)
    else {
      buffer.busy = true
      try TupsonJsoniterAccess.writeToStream(codec, value, out, buffer.bytes, config)
      finally buffer.busy = false
    }
  }

  private def streamConfig(spaces: Int): WriterConfig =
    if spaces <= 0 then baseStreamConfig else baseStreamConfig.withIndentionStep(spaces)

  // jsoniter's message when a value doesn't fit the array given to writeToSubArrayReentrant.
  private val bufferExceeded = "`buf` length exceeded"
  private val maxLineBuffer = 1 << 30

  def writeArray[A](values: Iterator[A], out: JsonWriter, sort: Boolean, element: JsonRW[A]): Unit = {
    out.writeArrayStart()
    while values.hasNext do element.encode(values.next(), out, sort)
    out.writeArrayEnd()
  }

  /** Writes `fields` as a JSON object, in key order when `sort` is set, otherwise in iteration order. */
  def writeObject[A](fields: Map[String, A], out: JsonWriter, sort: Boolean, element: JsonRW[A]): Unit = {
    out.writeObjectStart()
    if sort then {
      val keys = fields.keysIterator.toArray.sorted
      var index = 0
      while index < keys.length do {
        val key = keys(index)
        out.writeKey(key)
        element.encode(fields(key), out, sort)
        index = index + 1
      }
    } else {
      val entries = fields.iterator
      while entries.hasNext do {
        val (key, value) = entries.next()
        out.writeKey(key)
        element.encode(value, out, sort)
      }
    }
    out.writeObjectEnd()
  }

  /** One writer for the whole array: output goes out in buffer-sized chunks and is flushed once. */
  def writeArrayStream[A](values: IterableOnce[A], out: OutputStream, spaces: Int, sort: Boolean, element: JsonRW[A])
      : Unit = {
    val codec = new WriteOnlyCodec[Iterator[A]] {
      def encodeValue(values: Iterator[A], out: JsonWriter): Unit = writeArray(values, out, sort, element)
    }
    writeToStream(values.iterator, out, streamConfig(spaces))(using codec)
    out.flush()
  }

  /** NDJSON. A single jsoniter writer would put commas between top-level values, so each value is written into
    * one reused byte array, which grows when a value doesn't fit, and then copied to the stream with a newline.
    * The stream is flushed once at the end.
    */
  def writeLines[A](values: IterableOnce[A], out: OutputStream, sort: Boolean, element: JsonRW[A]): Unit = {
    val codec = new TupsonWriter(element, sort)
    var buf = new Array[Byte](1024)
    val it = values.iterator
    while it.hasNext do {
      val value = it.next()
      var end = -1
      while end < 0 do {
        try end = writeToSubArrayReentrant(value, buf, 0, buf.length - 1)(using codec)
        catch {
          case e: ArrayIndexOutOfBoundsException if e.getMessage == bufferExceeded && buf.length < maxLineBuffer =>
            buf = new Array[Byte](buf.length * 2)
        }
      }
      buf(end) = '\n'
      out.write(buf, 0, end + 1)
    }
    out.flush()
  }
}
