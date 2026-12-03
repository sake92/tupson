package ba.sake.tupson

import com.github.plokhotnyuk.jsoniter_scala.core.JsonReader
import TupsonReader.DecodeContext

/** A union tries its alternatives in turn, and each may parse the unions nested in the value again, which takes time
  * exponential in their depth. So inside an outer union each inner union's result is kept until the outer one is
  * decided, keyed by its codec and path: a path names one JSON node, so the next alternative gets the same result
  * without parsing again. One per DecodeContext, made by the first union it decodes.
  */
private[tupson] final class UnionResults {
  private var nesting = 0
  private var results: java.util.HashMap[UnionResults.Key, UnionResults.Result] = null

  def decode[A](codec: AnyRef, in: JsonReader, ctx: DecodeContext, decode: () => A): A =
    if nesting == 0 then {
      nesting = 1
      try decode()
      finally {
        nesting = 0
        results = null
      }
    } else decodeInner(codec, in, ctx, decode)

  private def decodeInner[A](codec: AnyRef, in: JsonReader, ctx: DecodeContext, decode: () => A): A = {
    if results == null then results = new java.util.HashMap
    val key = UnionResults.Key(codec, ctx.pathKey())
    val cached = results.get(key)
    if cached != null then {
      in.skip() // parsed, so validated, when its result was kept
      ctx.replaceErrorsAfter(ctx.errorCount)(_ => cached.errors)
      cached.value.asInstanceOf[A]
    } else {
      val before = ctx.errorCount
      val limited = ctx.errorLimitReached
      nesting = nesting + 1
      val value =
        try decode()
        finally nesting = nesting - 1
      // Past the error limit errors are dropped, so a failure could look like a success: don't keep it.
      if !limited && !ctx.errorLimitReached then {
        val errors = ctx.takeErrorsAfter(before)
        ctx.replaceErrorsAfter(before)(_ => errors)
        results.put(key, UnionResults.Result(value, errors))
      }
      value
    }
  }
}

private[tupson] object UnionResults {
  private final case class Key(codec: AnyRef, path: String)
  private final case class Result(value: Any, errors: Vector[ParseError])
}
