package ba.sake.tupson

import java.io.{ByteArrayInputStream, InputStream}
import java.nio.charset.StandardCharsets.UTF_8
import ba.sake.tupson.{*, given}

class JsonStreamSuite extends munit.FunSuite {
  import JsonStreamSuite.*

  test("parse the elements of a top-level array") {
    val stream = input("""[ {"name":"a","id":1} ,{"name":"b","id":2}]""").parseJsonArray[Item]
    assertEquals(stream.toList, List(Item("a", 1), Item("b", 2)))
  }

  test("report element positions beyond Int.MaxValue") {
    // A stream can outlast 2^31 elements; its index must not wrap negative in error paths.
    val ctx = new TupsonReader.DecodeContext
    ctx.withIndex(Int.MaxValue.toLong + 1)(ctx.fail("bad"))
    assertEquals(ctx.result(()).left.map(_.errors), Left(Seq(ParseError("$[2147483648]", "bad", None))))
  }

  test("parse an empty array") {
    for json <- Seq("[]", " [ ] \n") do assertEquals(input(json).parseJsonArray[Item].toList, Nil)
  }

  test("parse NDJSON, ignoring blank lines and a trailing newline") {
    val json = "{\"name\":\"a\",\"id\":1}\n\n{\"name\":\"b\",\"id\":2}\r\n"
    assertEquals(input(json).parseJsonLines[Item].toList, List(Item("a", 1), Item("b", 2)))
  }

  test("parse empty NDJSON") {
    for json <- Seq("", " \n\n ") do assertEquals(input(json).parseJsonLines[Item].toList, Nil)
  }

  test("keep strings with separators, escapes and newlines intact") {
    val names = List("a,b", "]", "}{", "say \"hi\"", "back\\slash", "line\nbreak", "č😀")
    val items = names.zipWithIndex.map(Item(_, _))
    val array = items.map(_.toJson()).mkString("[", ",", "]")
    val lines = items.map(_.toJson()).mkString("\n")
    assertEquals(input(array).parseJsonArray[Item].toList, items)
    assertEquals(input(lines).parseJsonLines[Item].toList, items)
  }

  test("parse scalar and nested values") {
    assertEquals(input("[1, 2 ,3]").parseJsonArray[Int].toList, List(1, 2, 3))
    assertEquals(input("[[1],[],[2,3]]").parseJsonArray[List[Int]].toList, List(List(1), Nil, List(2, 3)))
    assertEquals(input("1 2\n3").parseJsonLines[Int].toList, List(1, 2, 3))
  }

  test("report validation errors with the value's index") {
    val json = """[{"name":"a","id":1},{"name":"b","id":false},{"name":"c","id":3}]"""
    val stream = input(json).parseJsonArray[Item]
    assertEquals(stream.next(), Item("a", 1))
    val error = intercept[ParsingException](stream.next())
    assertEquals(error.errors, Seq(ParseError("$[1].id", "should be Int but it is Boolean", Some("false"))))
  }

  test("continue after validation errors with results") {
    val json = "{\"name\":\"a\",\"id\":1}\n{\"id\":\"x\"}\n{\"name\":\"c\",\"id\":3}\n"
    val results = input(json).parseJsonLines[Item].results.toList
    assertEquals(results.collect { case Right(item) => item }, List(Item("a", 1), Item("c", 3)))
    val errors = results.collect { case Left(e) => e.errors.map(_.path) }
    assertEquals(errors, List(Seq("$[1].id", "$[1].name")))
  }

  test("end the stream on malformed JSON") {
    for (json, valid) <- Seq("[1,2" -> 2, "[1,2}" -> 2, "[1,,2]" -> 1, "[1] 2" -> 1, "{}" -> 0, "1 x" -> 1) do {
      val stream =
        if json.startsWith("[") || json == "{}" then input(json).parseJsonArray[Int]
        else input(json).parseJsonLines[Int]
      val read = List.newBuilder[Int]
      interceptMessage[TupsonException]("JSON parsing exception") {
        while stream.hasNext do read += stream.next()
      }
      assertEquals(read.result().size, valid, json)
      assert(!stream.hasNext, json)
    }
  }

  test("read lazily, one value at a time") {
    val items = List.tabulate(20000)(id => Item("item", id))
    val bytes = items.map(_.toJson()).mkString("[", ",", "]").getBytes(UTF_8)
    val counting = new CountingInputStream(bytes)
    val stream = counting.parseJsonArray[Item]
    assertEquals(counting.bytesRead, 0L)
    assertEquals(stream.next(), items.head)
    assert(counting.bytesRead < bytes.length / 4, s"read ${counting.bytesRead} of ${bytes.length} bytes")
    assertEquals(stream.toList, items.tail)
  }

  test("close the input stream") {
    val counting = new CountingInputStream("[1,2,3]".getBytes(UTF_8))
    val stream = counting.parseJsonArray[Int]
    assertEquals(stream.next(), 1)
    stream.close()
    assert(counting.closed)
    assert(!stream.hasNext)
  }

  test("allow nested parsing from a codec") {
    val json = """["{\"name\":\"a\",\"id\":1}","{\"name\":\"b\",\"id\":2}"]"""
    assertEquals(input(json).parseJsonArray[Wrapped].toList, List(Wrapped(Item("a", 1)), Wrapped(Item("b", 2))))
  }
}

object JsonStreamSuite {
  case class Item(name: String, id: Int) derives JsonRW

  case class Wrapped(item: Item)
  object Wrapped {
    given JsonRW[Wrapped] = JsonRW[String].bimap(json => Wrapped(json.parseJson[Item]))(_.item.toJson())
  }

  def input(json: String): InputStream = new ByteArrayInputStream(json.getBytes(UTF_8))

  final class CountingInputStream(bytes: Array[Byte]) extends InputStream {
    private val underlying = new ByteArrayInputStream(bytes)
    var bytesRead: Long = 0
    var closed = false

    override def read(): Int = {
      val b = underlying.read()
      if b >= 0 then bytesRead += 1
      b
    }
    override def read(buf: Array[Byte], off: Int, len: Int): Int = {
      val n = underlying.read(buf, off, len)
      if n > 0 then bytesRead += n
      n
    }
    override def close(): Unit = closed = true
  }
}
