package ba.sake.tupson

import java.io.InputStream
import com.github.plokhotnyuk.jsoniter_scala.core.{JsonReader, JsonReaderException, ReaderConfig, TupsonJsoniterAccess}
import TupsonReader.{DecodeContext, syntaxError}

/** Lazily parses a sequence of JSON values from a stream, one value per `next()`.
  *
  * Memory use is bounded by the largest single value, not the whole input. Validation errors carry the value's
  * position, e.g. `$[3].name`. Iterating throws a [[ParsingException]] for the first invalid value; use [[results]] to
  * receive validation errors as values and keep going. Malformed JSON is fatal either way: it throws a
  * [[TupsonException]] and ends the stream.
  *
  * Closing the stream closes the underlying `InputStream`.
  */
final class JsonStream[A] private[tupson] (input: InputStream, rw: JsonRW[A], array: Boolean)
    extends Iterator[A],
      AutoCloseable {
  import JsonStream.*

  private val in: JsonReader = TupsonJsoniterAccess.streamReader(TupsonReader.skipByteOrderMark(input), ReaderConfig)
  private var state = Start
  private var index = 0L

  def hasNext: Boolean = {
    state match {
      case Start =>
        syntax {
          if array then {
            if !in.isNextToken('[') then in.decodeError("expected '['")
            if in.isNextToken(']') then finish()
            else {
              in.rollbackToken()
              state = Ready
            }
          } else nextLine()
        }
      case AfterValue =>
        syntax {
          if array then
            in.nextToken() match {
              case ',' => state = Ready
              case ']' => finish()
              case _   => in.arrayEndOrCommaError()
            }
          else nextLine()
        }
      case _ => ()
    }
    state == Ready
  }

  def next(): A = nextResult() match {
    case Right(value) => value
    case Left(error)  => throw error
  }

  /** The same values as `Either`s. A value that fails validation is a `Left`, and iteration continues after it. */
  def results: Iterator[Either[ParsingException, A]] = new Iterator[Either[ParsingException, A]] {
    def hasNext: Boolean = JsonStream.this.hasNext
    def next(): Either[ParsingException, A] = nextResult()
  }

  def close(): Unit = {
    state = Done
    input.close()
  }

  private def nextResult(): Either[ParsingException, A] = {
    if !hasNext then throw new NoSuchElementException("no more JSON values")
    val ctx = new DecodeContext
    val value =
      try syntax(ctx.withIndex(index)(rw.decode(in, ctx)))
      catch {
        case e: TupsonException =>
          state = Done
          throw e
      }
    index = index + 1
    state = AfterValue
    ctx.result(value)
  }

  private def nextLine(): Unit =
    state = if TupsonJsoniterAccess.skipWhitespaces(in) then Ready else Done

  private def finish(): Unit = {
    state = Done
    TupsonJsoniterAccess.endOfInputOrError(in)
  }

  private inline def syntax[T](inline read: T): T =
    try read
    catch {
      case e: JsonReaderException =>
        state = Done
        throw syntaxError(e)
    }
}

private object JsonStream {
  private final val Start = 0
  private final val Ready = 1
  private final val AfterValue = 2
  private final val Done = 3
}
