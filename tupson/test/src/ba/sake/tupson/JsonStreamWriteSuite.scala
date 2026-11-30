package ba.sake.tupson

import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import java.nio.charset.StandardCharsets.UTF_8
import ba.sake.tupson.{*, given}

class JsonStreamWriteSuite extends munit.FunSuite {
  import JsonStreamWriteSuite.*

  private val items = List(Item("a", 1), Item("č😀 \"x\"\n", 2), Item("c", 3))

  test("write an array that matches toJson") {
    for {
      spaces <- Seq(0, 2)
      sort <- Seq(false, true)
    } {
      val out = new RecordingStream
      items.writeJsonArray(out, spaces, sort)
      assertEquals(out.text, items.toJson(spaces, sort))
    }
  }

  test("write empty sequences") {
    val array = new RecordingStream
    List.empty[Item].writeJsonArray(array)
    assertEquals(array.text, "[]")
    val lines = new RecordingStream
    List.empty[Item].writeJsonLines(lines)
    assertEquals(lines.text, "")
  }

  test("write one value per line") {
    val out = new RecordingStream
    items.writeJsonLines(out)
    assertEquals(out.text, items.map(_.toJson()).mkString("", "\n", "\n"))
    assertEquals(out.text.count(_ == '\n'), items.size)
  }

  test("write sorted keys per line") {
    val out = new RecordingStream
    List(Item("a", 1)).writeJsonLines(out, sort = true)
    assertEquals(out.text, "{\"id\":1,\"name\":\"a\"}\n")
  }

  test("consume an iterator once, one value at a time") {
    var produced = 0
    def values = Iterator.tabulate(5) { i => produced += 1; Item("x", i) }
    val array = new RecordingStream
    values.writeJsonArray(array)
    assertEquals(produced, 5)
    val lines = new RecordingStream
    values.writeJsonLines(lines)
    assertEquals(produced, 10)
    assertEquals(new ByteArrayInputStream(lines.toByteArray).parseJsonLines[Item].toList.map(_.id), List(0, 1, 2, 3, 4))
  }

  test("write NDJSON values larger than the stream buffer") {
    val big = Item("x" * 5000, 1)
    val values = List(Item("a", 0), big, Item("b", 2), Item("é" * 3000, 3))
    val out = new RecordingStream
    values.writeJsonLines(out)
    assertEquals(new ByteArrayInputStream(out.toByteArray).parseJsonLines[Item].toList, values)
  }

  test("write a large array in chunks and flush once without closing") {
    val values = List.tabulate(10000)(i => Item("item", i))
    val out = new RecordingStream
    values.writeJsonArray(out)
    assert(out.writes > 1)
    assertEquals(out.flushes, 1)
    assert(!out.closed)
    assertEquals(new ByteArrayInputStream(out.toByteArray).parseJsonArray[Item].toList, values)
  }

  test("flush lines once without closing") {
    val out = new RecordingStream
    items.writeJsonLines(out)
    assertEquals(out.flushes, 1)
    assert(!out.closed)
  }

  test("allow nested toJson from a codec") {
    val values = List(Wrapped(Item("a", 1)), Wrapped(Item("b", 2)))
    val array = new RecordingStream
    values.writeJsonArray(array)
    assertEquals(array.text, values.toJson())
    val lines = new RecordingStream
    values.writeJsonLines(lines)
    assertEquals(lines.text, values.map(_.toJson()).mkString("", "\n", "\n"))
  }

  test("propagate a codec's own ArrayIndexOutOfBoundsException without retrying") {
    var calls = 0
    given JsonRW[Broken] = JsonRW[String].bimap(_ => Broken()) { _ =>
      calls += 1
      throw new ArrayIndexOutOfBoundsException("boom")
    }
    val out = new RecordingStream
    interceptMessage[ArrayIndexOutOfBoundsException]("boom")(List(Broken()).writeJsonLines(out))
    assertEquals(calls, 1)
  }
}

object JsonStreamWriteSuite {
  case class Item(name: String, id: Int) derives JsonRW

  case class Wrapped(item: Item)
  object Wrapped {
    given JsonRW[Wrapped] = JsonRW[String].bimap(json => Wrapped(json.parseJson[Item]))(_.item.toJson())
  }

  case class Broken()

  final class RecordingStream extends ByteArrayOutputStream {
    var flushes = 0
    var closed = false
    var writes = 0

    def text: String = new String(toByteArray, UTF_8)

    override def write(bytes: Array[Byte], offset: Int, length: Int): Unit = {
      writes += 1
      super.write(bytes, offset, length)
    }
    override def flush(): Unit = flushes += 1
    override def close(): Unit = closed = true
  }
}
