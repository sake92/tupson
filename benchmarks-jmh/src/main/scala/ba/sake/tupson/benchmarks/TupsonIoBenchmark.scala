package ba.sake.tupson.benchmarks

import java.io.{ByteArrayInputStream, OutputStream}
import java.util.concurrent.TimeUnit
import java.nio.charset.StandardCharsets.UTF_8
import com.github.plokhotnyuk.jsoniter_scala.core.scanJsonArrayFromStreamReentrant
import ba.sake.tupson.*
import org.openjdk.jmh.annotations.*

// Shaped like the HttpArena JSON workload.
private object Arena {
  case class Rating(score: Int, count: Int) derives JsonRW
  case class Item(
      id: Int,
      name: String,
      category: String,
      price: Long,
      quantity: Long,
      active: Boolean,
      tags: Seq[String],
      rating: Rating,
      total: Long = 0
  ) derives JsonRW
  case class Payload(items: Seq[Item], count: Int) derives JsonRW

  def payload(size: Int): Payload = {
    val items = (0 until size).map { i =>
      Item(i, s"Item $i", "electronics", 1000L + i, i % 7, i % 2 == 0, Seq("fast", "new"), Rating(i % 5, i * 3), i * 2L)
    }
    Payload(items, size)
  }

  // A custom codec that renders a field with a nested toJson() call, so the outer write must stay reentrant.
  case class EmbeddedRating(rating: Rating)
  object EmbeddedRating {
    given JsonRW[EmbeddedRating] =
      JsonRW[String].bimap(json => EmbeddedRating(json.parseJson[Rating]))(_.rating.toJson())
  }
  case class NestedItem(id: Int, name: String, rating: EmbeddedRating) derives JsonRW
  case class NestedPayload(items: Seq[NestedItem], count: Int) derives JsonRW

  def nestedPayload(size: Int): NestedPayload =
    NestedPayload((0 until size).map(i => NestedItem(i, s"Item $i", EmbeddedRating(Rating(i % 5, i * 3)))), size)
}

@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
@State(Scope.Thread)
class TupsonIoBenchmark {
  private val invalid = """{"id":false,"name":12,"location":{"zip":true},"scores":[false,1],"attributes":{}}"""

  @Setup
  def checkErrors(): Unit = {
    val paths = decodeInvalid().errors.map(_.path).toSet
    require(paths == Set("$.id", "$.name", "$.location.city", "$.location.zip", "$.scores[0]"))
  }

  @Benchmark def writeStream(output: TupsonIoBenchmark.Output): Long = output.writeStream()

  @Benchmark def writeStreamNested(output: TupsonIoBenchmark.Output): Long = output.writeStreamNested()

  @Benchmark def toJsonString(output: TupsonIoBenchmark.Output): Int = output.toJsonString()

  // Streaming: whole-document baselines vs. one value at a time, all from or to a stream.
  @Benchmark def readArrayWhole(s: TupsonIoBenchmark.Streams): Long = s.readArrayWhole()
  @Benchmark def readArrayIterator(s: TupsonIoBenchmark.Streams): Long = s.readArrayIterator()
  @Benchmark def readArrayJsoniterScan(s: TupsonIoBenchmark.Streams): Long = s.readArrayJsoniterScan()
  @Benchmark def readLinesIterator(s: TupsonIoBenchmark.Streams): Long = s.readLinesIterator()
  @Benchmark def writeArrayWhole(s: TupsonIoBenchmark.Streams): Long = s.writeArrayWhole()
  @Benchmark def writeArrayStream(s: TupsonIoBenchmark.Streams): Long = s.writeArrayStream()
  @Benchmark def writeLinesStream(s: TupsonIoBenchmark.Streams): Long = s.writeLinesStream()
  @Benchmark def writeLinesLoop(s: TupsonIoBenchmark.Streams): Long = s.writeLinesLoop()

  @Benchmark def decodeInvalid(): ParsingException =
    try {
      invalid.parseJson[BenchmarkData.Account]
      throw new AssertionError("Expected a parse error")
    } catch { case e: ParsingException => e }
}

object TupsonIoBenchmark {
  // Holds the item count, so only the output benchmarks run once per size.
  @State(Scope.Thread)
  class Output {
    @Param(Array("1", "50", "1000"))
    var items: Int = 0

    private var payload: Arena.Payload = scala.compiletime.uninitialized
    private var nested: Arena.NestedPayload = scala.compiletime.uninitialized
    private val out = new CountingOutputStream

    @Setup
    def prepare(): Unit = {
      payload = Arena.payload(items)
      nested = Arena.nestedPayload(items)
      require(writeStream() == toJsonString(), "Stream and string lengths differ for the ASCII payload")
      require(writeStreamNested() == nested.toJson().length, "Nested stream and string lengths differ")
    }

    def writeStream(): Long = {
      out.count = 0
      payload.writeJson(out)
      out.count
    }

    def writeStreamNested(): Long = {
      out.count = 0
      nested.writeJson(out)
      out.count
    }

    def toJsonString(): Int = payload.toJson().length
  }

  @State(Scope.Thread)
  class Streams {
    @Param(Array("1", "50", "1000"))
    var items: Int = 0

    private var values: Seq[Arena.Item] = scala.compiletime.uninitialized
    private var array: Array[Byte] = scala.compiletime.uninitialized
    private var lines: Array[Byte] = scala.compiletime.uninitialized
    private val out = new CountingOutputStream
    // Tupson's own codec adapter, so the jsoniter scan does the same per-value work as the iterator.
    private val scanCodec = new TupsonReader(summon[JsonRW[Arena.Item]])

    @Setup
    def prepare(): Unit = {
      values = Arena.payload(items).items
      array = values.toJson().getBytes(UTF_8)
      lines = values.map(_.toJson()).mkString("", "\n", "\n").getBytes(UTF_8)
      val ids = values.map(_.id.toLong).sum
      for (name, sum) <- Seq(
          "readArrayWhole" -> readArrayWhole(),
          "readArrayIterator" -> readArrayIterator(),
          "readArrayJsoniterScan" -> readArrayJsoniterScan(),
          "readLinesIterator" -> readLinesIterator()
        )
      do require(sum == ids, s"$name read the wrong values")
      for (name, count) <- Seq("writeArrayWhole" -> writeArrayWhole(), "writeArrayStream" -> writeArrayStream())
      do require(count == array.length, s"$name wrote $count bytes, expected ${array.length}")
      for (name, count) <- Seq("writeLinesStream" -> writeLinesStream(), "writeLinesLoop" -> writeLinesLoop())
      do require(count == lines.length, s"$name wrote $count bytes, expected ${lines.length}")
    }

    def readArrayWhole(): Long =
      new ByteArrayInputStream(array).parseJson[Seq[Arena.Item]].foldLeft(0L)(_ + _.id)

    def readArrayIterator(): Long = sumIds(new ByteArrayInputStream(array).parseJsonArray[Arena.Item])

    def readLinesIterator(): Long = sumIds(new ByteArrayInputStream(lines).parseJsonLines[Arena.Item])

    def readArrayJsoniterScan(): Long = {
      var sum = 0L
      scanJsonArrayFromStreamReentrant(new ByteArrayInputStream(array)) { (item: Either[ParsingException, Arena.Item]) =>
        sum += item.fold(e => throw e, _.id)
        true
      }(using scanCodec)
      sum
    }

    def writeArrayWhole(): Long = {
      out.count = 0
      values.writeJson(out)
      out.count
    }

    def writeArrayStream(): Long = {
      out.count = 0
      values.writeJsonArray(out)
      out.count
    }

    def writeLinesStream(): Long = {
      out.count = 0
      values.writeJsonLines(out)
      out.count
    }

    // What a user would write without writeJsonLines: one writer and one flush per value.
    def writeLinesLoop(): Long = {
      out.count = 0
      values.foreach { value =>
        value.writeJson(out)
        out.write('\n')
      }
      out.count
    }

    private def sumIds(stream: JsonStream[Arena.Item]): Long = {
      var sum = 0L
      while stream.hasNext do sum += stream.next().id
      sum
    }
  }

  private final class CountingOutputStream extends OutputStream {
    var count: Long = 0

    override def write(value: Int): Unit = count += 1
    override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = count += length
  }
}
