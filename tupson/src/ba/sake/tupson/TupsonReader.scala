package ba.sake.tupson

import java.io.InputStream
import java.math.{BigDecimal, BigInteger, MathContext}
import java.nio.charset.StandardCharsets.UTF_8
import scala.collection.mutable.ArrayBuffer
import scala.collection.mutable.Builder
import scala.util.control.NonFatal
import com.github.plokhotnyuk.jsoniter_scala.core.*

/** A jsoniter codec used only for reading. */
private[tupson] abstract class ReadOnlyCodec[A] extends JsonValueCodec[A] {
  final def nullValue: A = null.asInstanceOf[A]

  final def encodeValue(value: A, out: JsonWriter): Unit =
    throw new UnsupportedOperationException("read adapter")
}

private[tupson] final class TupsonReader[A](codec: JsonRW[A]) extends ReadOnlyCodec[Either[ParsingException, A]] {
  // A byte order mark may start JSON text, and parsers may skip it (RFC 8259). Checking for it up front slowed small
  // documents down by 20%, so a failed parse checks for it instead, and parses again without it.

  def read(json: String): A =
    parse(readFromStringReentrant(json)(using this), json, skippedMark = false)

  def read(json: Array[Byte]): A =
    parse(readFromArrayReentrant(json)(using this), json, skippedMark = false)

  def read(in: InputStream): A =
    parse(readFromStreamReentrant(TupsonReader.skipByteOrderMark(in))(using this), null, skippedMark = true)

  def decodeValue(in: JsonReader, default: Either[ParsingException, A]): Either[ParsingException, A] = {
    val ctx = new TupsonReader.DecodeContext
    val value = codec.decode(in, ctx)
    ctx.result(value)
  }

  /** `input`, a String or bytes, is only read again on a syntax error. */
  private def parse(read: => Either[ParsingException, A], input: AnyRef, skippedMark: Boolean): A =
    try {
      read match {
        case Right(value) => value
        case Left(error)  => throw error
      }
    } catch {
      case e: JsonReaderException =>
        input match {
          case text: String if !skippedMark && text.startsWith("\uFEFF") =>
            val rest = text.substring(1)
            parse(readFromStringReentrant(rest)(using this), rest, skippedMark = true)
          case bytes: Array[Byte] if !skippedMark && TupsonReader.byteOrderMarkLength(bytes) == 3 =>
            parse(readFromSubArrayReentrant(bytes, 3, bytes.length)(using this), bytes, skippedMark = true)
          case text: String       => throw TupsonReader.syntaxError(e, text.getBytes(UTF_8))
          case bytes: Array[Byte] => throw TupsonReader.syntaxError(e, bytes)
          case _                  => throw TupsonReader.syntaxError(e)
        }
    }
}

private[tupson] object TupsonReader {
  private val maxErrors = 10

  /** Deepest JSON nesting a parse accepts. Decoding recurses once per level, so unbounded nesting would overflow the
    * stack; 512 levels fit in a 1MB stack (the JVM default) with room to spare, even before the JIT compiles the
    * decoders.
    */
  val maxDepth = 512

  /** Wraps a jsoniter syntax error; malformed JSON is always fatal. The message says what was expected and at which
    * byte, then shows the input around that byte, when there is one, with a caret under it:
    * {{{
    * Invalid JSON at byte 20: expected '"'
    *   {"name":"a","age":1,}
    *                       ^
    * }}}
    */
  def syntaxError(cause: JsonReaderException, input: Array[Byte] = null): TupsonException = {
    val text = cause.getMessage
    val offsetAt = text.indexOf(", offset: 0x")
    val (problem, offset) =
      if offsetAt < 0 then (text.linesIterator.nextOption().getOrElse(text), -1L)
      else {
        val hex = text.substring(offsetAt + 12).takeWhile(Character.digit(_, 16) >= 0)
        // jsoniter reports a bad first byte at offset 0xffffffff, one before the start.
        (text.substring(0, offsetAt), math.max(0L, java.lang.Long.parseLong(hex, 16).toInt.toLong))
      }
    val message =
      if offset < 0 then s"Invalid JSON: $problem"
      else s"Invalid JSON at byte $offset: $problem" + excerpt(input, offset.toInt)
    TupsonException(message, cause)
  }

  /** Up to 40 bytes of `input` before `offset` and 20 after, on one line, with a caret under `offset`. */
  private def excerpt(input: Array[Byte], offset: Int): String =
    if input == null || input.isEmpty || offset < 0 || offset > input.length then ""
    else {
      def isContinuation(i: Int) = i < input.length && (input(i) & 0xc0) == 0x80
      var start = math.max(0, offset - 40)
      while start < offset && isContinuation(start) do start += 1
      var end = math.min(input.length, offset + 20)
      while end > offset && isContinuation(end) do end -= 1
      def show(from: Int, until: Int) =
        new String(input, from, until - from, UTF_8).map(c => if Character.isISOControl(c) then ' ' else c)
      val before = (if start > 0 then "..." else "") + show(start, offset)
      val after = show(offset, end) + (if end < input.length then "..." else "")
      if (before + after).isBlank then "" else s"\n  $before$after\n  ${" " * before.length}^"
    }

  def byteOrderMarkLength(json: Array[Byte]): Int =
    if json.length >= 3 && json(0) == 0xef.toByte && json(1) == 0xbb.toByte && json(2) == 0xbf.toByte then 3 else 0

  /** `in` without the UTF-8 byte order mark it may start with. */
  def skipByteOrderMark(in: InputStream): InputStream = new InputStream {
    private var head: Array[Byte] = null
    private var headAt = 0

    private def start(): Unit = if head == null then {
      val bytes = new Array[Byte](3)
      var count = 0
      var n = 0
      while count < 3 && { n = in.read(bytes, count, 3 - count); n > 0 } do count += n
      head = if byteOrderMarkLength(bytes) == 3 && count == 3 then Array.emptyByteArray else bytes.take(count)
    }

    def read(): Int = {
      start()
      if headAt < head.length then { headAt += 1; head(headAt - 1) & 0xff }
      else in.read()
    }

    override def read(bytes: Array[Byte], offset: Int, length: Int): Int = {
      start()
      if length == 0 then 0
      else if headAt < head.length then {
        val count = math.min(length, head.length - headAt)
        System.arraycopy(head, headAt, bytes, offset, count)
        headAt += count
        count
      } else in.read(bytes, offset, length)
    }

    override def available(): Int = if head == null then 0 else head.length - headAt + in.available()
  }

  def replay[A](json: Array[Byte], codec: JsonRW[A], ctx: DecodeContext): A =
    readFromArrayReentrant(json)(using
      new ReadOnlyCodec[A] {
        def decodeValue(in: JsonReader, default: A): A = codec.decode(in, ctx)
      }
    )

  inline def readObject[A](in: JsonReader, ctx: DecodeContext)(inline read: A): A =
    readToken(in, ctx, "Object", null.asInstanceOf[A])(_ == '{') {
      in.nextToken()
      read
    }

  inline def readObjectFields(in: JsonReader)(inline readField: Int => Unit): Unit =
    readObjectMembers(in)(in.readKeyAsCharBuf())(readField)

  inline def readObjectMembers[K](in: JsonReader)(inline readKey: K)(inline readMember: K => Unit): Unit =
    if !in.isNextToken('}') then {
      in.rollbackToken()
      var more = true
      while more do {
        val key = readKey
        readMember(key)
        more = in.isNextToken(',')
      }
      if !in.isCurrentToken('}') then in.objectEndOrCommaError()
    }

  def readDiscriminator(in: JsonReader, ctx: DecodeContext, key: String): String = {
    in.setMark()
    in.nextToken()
    var tag: String = null
    var found = false
    if !in.isNextToken('}') then {
      in.rollbackToken()
      var more = true
      try
        while more && !found do {
          val length = in.readKeyAsCharBuf()
          if in.isCharBufEqualsTo(length, key) then {
            found = true
            tag = ctx.withField(key) {
              readToken(in, ctx, "String", null: String)(_ == '"')(in.readString(null))
            }
          } else {
            skipValue(in)
            more = in.isNextToken(',')
          }
        }
      catch {
        // The mark keeps everything read since the object started in the buffer, up to its size limit.
        case e: JsonReaderException if e.getMessage.startsWith("too long part of input exceeded 'maxBufSize'") =>
          throw discriminatorTooLate(key, e)
      }
      if !found && !in.isCurrentToken('}') then in.objectEndOrCommaError()
    }
    // Release the reader's mark before the subtype codec reads the object.
    in.rollbackToMark()
    if !found then ctx.withField(key)(ctx.fail("missing"))
    tag
  }

  private def discriminatorTooLate(key: String, cause: JsonReaderException): TupsonException =
    TupsonException(
      s"Discriminator '$key' not found in the first ${ReaderConfig.maxBufSize / (1024 * 1024)} MiB of an object read " +
        s"from a stream: write '$key' before the other fields",
      cause
    )

  def skipTaggedObject(in: JsonReader, ctx: DecodeContext, key: String): Unit = {
    in.nextToken()
    var seen = false
    readObjectFields(in) { length =>
      if in.isCharBufEqualsTo(length, key) then {
        if seen then ctx.duplicateKey(key)
        seen = true
      }
      skipValue(in)
    }
  }

  inline def readArray[A, C](
      in: JsonReader,
      ctx: DecodeContext,
      element: JsonRW[A],
      expected: String,
      inline empty: C
  )(inline newBuilder: Builder[A, C]): C =
    readToken(in, ctx, expected, empty)(_ == '[') {
      in.nextToken()
      if in.isNextToken(']') then empty
      else {
        in.rollbackToken()
        val values = newBuilder
        val before = ctx.errorCount
        var index = 0
        var more = true
        while more do {
          if ctx.errorLimitReached then skipValue(in)
          else {
            val value = ctx.withIndex(index)(element.decode(in, ctx))
            if ctx.errorCount == before then values.addOne(value)
          }
          index = index + 1
          more = in.isNextToken(',')
        }
        if !in.isCurrentToken(']') then in.arrayEndOrCommaError()
        if ctx.errorCount == before then values.result() else empty
      }
    }

  def isNumber(token: Byte): Boolean =
    token == '-' || (token >= '0' && token <= '9')

  def readExactDecimal(in: JsonReader): BigDecimal =
    in.readBigDecimal(null, MathContext.UNLIMITED, Int.MaxValue, Int.MaxValue).bigDecimal

  /** An exact decimal within jsoniter's default digit and scale limits, so input like `1e1000000000` can't become a
    * value that is ruinously expensive to compute with.
    */
  def readBigDecimal(in: JsonReader): BigDecimal =
    in.readBigDecimal(null, MathContext.UNLIMITED, JsonReader.bigDecimalScaleLimit, JsonReader.bigDecimalDigitsLimit)
      .bigDecimal

  /** jsoniter reads a number too large for a Double or Float as infinity; reject it like an out-of-range integer. */
  def finiteDouble(in: JsonReader, value: Double): Double =
    if java.lang.Double.isFinite(value) then value else in.decodeError("value is out of range")

  def finiteFloat(in: JsonReader, value: Float): Float =
    if java.lang.Float.isFinite(value) then value else in.decodeError("value is out of range")

  /** Reads a number with `read`. A well-formed number that `read` rejects (out of range, or a fraction or exponent
    * where an integer is expected) is a value error at the current path; only malformed JSON stays a fatal syntax
    * error.
    */
  inline def readNumber[A](in: JsonReader, ctx: DecodeContext, expected: String, fallback: A, integral: Boolean = true)(
      inline read: A
  ): A =
    readToken(in, ctx, expected, fallback)(isNumber) {
      in.setMark()
      try {
        val value = read
        in.resetMark()
        value
      } catch {
        case _: JsonReaderException =>
          in.rollbackToMark()
          invalidNumber(in, ctx, expected, integral)
          fallback
      }
    }

  private def invalidNumber(in: JsonReader, ctx: DecodeContext, expected: String, integral: Boolean): Unit = {
    in.setMark()
    readExactDecimal(in) // throws if the number is malformed JSON
    in.rollbackToMark()
    val raw = new String(in.readRawValAsBytes(), UTF_8)
    val decimal = integral && raw.exists(c => c == '.' || c == 'e' || c == 'E')
    ctx.fail(s"expected $expected", Some(raw.take(100)), if decimal then null else "out of range")
  }

  /** Reads a JSON string and converts it with `parse`. A string `parse` rejects is a value error at the current path.
    */
  inline def readStringValue[A](in: JsonReader, ctx: DecodeContext, expected: String, example: String = null)(
      inline parse: String => A
  ): A =
    readToken(in, ctx, expected, null.asInstanceOf[A], example)(_ == '"') {
      val text = in.readString(null)
      try parse(text)
      catch {
        case NonFatal(_) =>
          ctx.fail(expectation(expected, example), Some(text.toJson().take(100)))
          null.asInstanceOf[A]
      }
    }

  /** Reads a JSON string with one of jsoniter's own parsers, like `in.readInstant(null)`, which read the bytes without
    * making a String. A string `read` rejects is a value error at the current path.
    */
  inline def readParsedString[A](in: JsonReader, ctx: DecodeContext, expected: String, example: String)(
      inline read: A
  ): A =
    readToken(in, ctx, expected, null.asInstanceOf[A], example)(_ == '"') {
      in.setMark()
      try {
        val value = read
        in.resetMark()
        value
      } catch {
        case _: JsonReaderException =>
          in.rollbackToMark()
          val text = in.readString(null) // throws if the string is malformed JSON
          ctx.fail(expectation(expected, example), Some(text.toJson().take(100)))
          null.asInstanceOf[A]
      }
    }

  /** Reads a value if the next token is one `accepts`; otherwise reports a wrong JSON type, naming `expected` and, when
    * given, an `example` of the expected form.
    */
  inline def readToken[A](in: JsonReader, ctx: DecodeContext, expected: String, fallback: A, example: String = null)(
      inline accepts: Byte => Boolean
  )(inline read: A): A = {
    val token = in.nextToken()
    in.rollbackToken()
    if accepts(token) then read
    else {
      mismatch(in, ctx, token, expected, example)
      fallback
    }
  }

  def mismatch(in: JsonReader, ctx: DecodeContext, token: Byte, expected: String, example: String): Unit = {
    val (actual, value) = token match {
      case '"'       => ("String", Some(in.readString(null).toJson().take(100)))
      case 't' | 'f' => ("Boolean", Some(in.readBoolean().toString))
      case 'n'       =>
        in.nextToken()
        ("Null", Some(in.readNullOrError("null", "expected null")))
      case '[' | '{' =>
        skipValue(in)
        (if token == '[' then "an array" else "an object", None)
      case b if isNumber(b) => ("Number", Some(in.readNumber(null).toString))
      case _                => in.decodeError("expected JSON value")
    }
    val problem = expectation(expected, example)
    if value.isEmpty then ctx.fail(s"$problem, got $actual") else ctx.fail(problem, value)
  }

  /** "expected Instant like '2024-01-02T03:04:05Z'" */
  def expectation(expected: String, example: String): String =
    if example == null then s"expected $expected" else s"expected $expected like '$example'"

  /** "expected one of "Red", "DarkBlue"", naming up to five. */
  def oneOf(names: Array[String]): String = {
    val shown = names.iterator.take(5).map(_.toJson()).mkString(", ")
    if names.length <= 5 then s"expected one of $shown" else s"expected one of $shown, … (${names.length - 5} more)"
  }

  /** The names `got` was most likely meant to be, at most three, comparing without case: the one equal to it, else
    * those starting with it, else the closest within two edits. Like deder's task suggestions, but only close ones:
    * errors already list the valid names.
    */
  def suggestions(got: String, names: Array[String]): Seq[String] = {
    val lower = got.toLowerCase
    val same = names.filter(_.equalsIgnoreCase(got))
    if same.nonEmpty then same.toSeq.take(3)
    else {
      val prefixed = if lower.isEmpty then Array.empty[String] else names.filter(_.toLowerCase.startsWith(lower))
      if prefixed.nonEmpty then prefixed.toSeq.sortBy(_.length).take(3)
      else if got.length > 64 then Nil
      else {
        // Two edits turn any three-letter word into most others: short words get one.
        val allowed = if got.length < 6 then 1 else 2
        val close = names.map(name => name -> editDistance(lower, name.toLowerCase)).filter(_._2 <= allowed)
        if close.isEmpty then Nil
        else {
          val best = close.minBy(_._2)._2
          close.filter(_._2 == best).map(_._1).toSeq.take(3)
        }
      }
    }
  }

  /** "did you mean "Red"?", for an unknown name; null without a suggestion. */
  def didYouMean(got: String, names: Array[String]): String = {
    val names2 = suggestions(got, names)
    if names2.isEmpty then null else s"did you mean ${names2.map(_.toJson()).mkString(" or ")}?"
  }

  private def editDistance(a: String, b: String): Int =
    if math.abs(a.length - b.length) > 2 then 3
    else {
      var previous = Array.tabulate(b.length + 1)(identity)
      for i <- 1 to a.length do {
        val current = new Array[Int](b.length + 1)
        current(0) = i
        for j <- 1 to b.length do
          current(j) =
            if a.charAt(i - 1) == b.charAt(j - 1) then previous(j - 1)
            else 1 + math.min(previous(j - 1), math.min(previous(j), current(j - 1)))
        previous = current
      }
      previous(b.length)
    }

  // Validate ignored values. JsonReader.skip can pass over malformed literals and containers.
  def skipValue(in: JsonReader, depth: Int = 0): Unit = {
    if depth == 128 then in.decodeError("skipped value exceeds nesting limit")
    in.nextToken() match {
      case start @ ('[' | '{') =>
        val end: Byte = if start == '[' then ']' else '}'
        if !in.isNextToken(end) then {
          in.rollbackToken()
          var more = true
          while more do {
            if start == '{' then in.readKeyAsCharBuf()
            skipValue(in, depth + 1)
            more = in.isNextToken(',')
          }
          if !in.isCurrentToken(end) then {
            if start == '[' then in.arrayEndOrCommaError()
            else in.objectEndOrCommaError()
          }
        }
      case 'n'   => in.readNullOrError((), "expected null")
      case token =>
        in.rollbackToken()
        token match {
          case '"'              => in.readStringAsCharBuf()
          case 't' | 'f'        => in.readBoolean()
          case b if isNumber(b) => in.readNumber(null)
          case _                => in.decodeError("expected JSON value")
        }
        ()
    }
  }

  final class DecodeContext {
    private var errors = Vector.empty[ParseError]
    private lazy val pathEntries = ArrayBuffer.empty[PathEntry]
    private var pathDepth = 0
    // Unions being decoded, and the results of the inner ones; made by the first union (see UnionResults).
    private[tupson] var unions: UnionResults = null

    def errorCount: Int = errors.size

    /** Removes and returns the errors reported after the first `count`. */
    def takeErrorsAfter(count: Int): Vector[ParseError] = {
      val taken = errors.drop(count)
      errors = errors.take(count)
      taken
    }

    /** Replaces the errors reported after the first `count`, keeping at most `maxErrors` in all. */
    def replaceErrorsAfter(count: Int)(update: Vector[ParseError] => Vector[ParseError]): Unit =
      errors = (errors.take(count) ++ update(errors.drop(count))).take(maxErrors)

    def errorLimitReached: Boolean = errorCount >= maxErrors

    // The current path, without the ambiguity of renderPath: field "a.b" and field "b" in field "a" differ here.
    def pathKey(): String = {
      val key = new StringBuilder
      var depth = 0
      while depth < pathDepth do {
        val entry = pathEntries(depth)
        if entry.field == null then key.append('[').append(entry.index)
        else key.append('.').append(entry.field.length).append(':').append(entry.field)
        depth = depth + 1
      }
      key.toString
    }

    /** Runs `read`, then `onValid` on its result if `read` reported no new errors, otherwise returns `fallback`. */
    inline def ifValid[A, B](inline read: A)(inline onValid: A => B)(inline fallback: B): B = {
      val before = errorCount
      val value = read
      if errorCount == before then onValid(value) else fallback
    }

    def duplicateKey(key: String): Nothing =
      withField(key) {
        val path = renderPath()
        throw DuplicateKeyException(path)
      }

    /** Enters a field's path without try/finally, for generated code: an exception leaves the path entry behind, so a
      * caller that recovers from one must restore it with resetPath.
      */
    def enterField(key: String): Unit = pushPathEntry(key, 0)
    def exitField(): Unit = pathDepth = pathDepth - 1

    def pathMark: Int = pathDepth
    def resetPath(mark: Int): Unit = pathDepth = mark

    inline def withField[A](key: String)(inline read: A): A =
      withPathEntry(key, 0)(read)

    inline def withIndex[A](index: Long)(inline read: A): A =
      withPathEntry(null, index)(read)

    /** Reports `problem` at the current path, like `expected Int`, with the JSON `value` found there (", got 1.5") and
      * a `note` on it (" (out of range)").
      */
    def fail(problem: String, value: Option[Any] = None, note: String = null): Unit =
      if !errorLimitReached then {
        val path = renderPath()
        val got = value.fold("")(v => s", got $v")
        val noted = if note == null then "" else s" ($note)"
        errors = errors.appended(ParseError(path, problem + got + noted, value))
      }

    def result[A](value: A): Either[ParsingException, A] =
      if errors.isEmpty then Right(value) else Left(new ParsingException(errors))

    private inline def withPathEntry[A](field: String, index: Long)(inline read: A): A = {
      pushPathEntry(field, index)
      try read
      finally pathDepth = pathDepth - 1
    }

    private def pushPathEntry(field: String, index: Long): Unit = {
      // Every level of JSON nesting enters a field or an index, so the path depth bounds recursion.
      if pathDepth == maxDepth then nestingTooDeep()
      if pathDepth == pathEntries.size then pathEntries.addOne(new PathEntry)
      val entry = pathEntries(pathDepth)
      entry.field = field
      entry.index = index
      pathDepth = pathDepth + 1
    }

    private def nestingTooDeep(): Nothing = {
      val path = renderPath()
      val shown = if path.length > 100 then path.take(100) + "..." else path
      throw TupsonException(s"JSON nesting exceeds $maxDepth levels at '$shown'")
    }

    private def renderPath(): String = {
      val path = new StringBuilder("$")
      var depth = 0
      while depth < pathDepth do {
        val entry = pathEntries(depth)
        if entry.field == null then path.append('[').append(entry.index).append(']')
        else path.append('.').append(entry.field)
        depth = depth + 1
      }
      path.toString
    }

    private final class PathEntry {
      var field: String = null
      var index: Long = 0L
    }
  }
}
