package ba.sake.tupson

// Decoding recurses once per nesting level: deep input must fail cleanly, not overflow the stack.
class NestingSuite extends munit.FunSuite {
  import NestingSuite.*

  private def arrays(depth: Int) = "[" * depth + "]" * depth

  test("accept nesting up to the limit") {
    // The innermost array has no elements, so `depth` arrays enter `depth - 1` indexes.
    assertEquals(arrays(TupsonReader.maxDepth + 1).parseJson[Json].toJson(), arrays(TupsonReader.maxDepth + 1))
  }

  test("reject nesting past the limit with a TupsonException") {
    val error = intercept[TupsonException](arrays(TupsonReader.maxDepth + 2).parseJson[Json])
    assert(!error.isInstanceOf[ParsingException], error)
    assert(error.getMessage.startsWith("JSON nesting exceeds 512 levels at '$[0][0][0]"), error.getMessage)
  }

  test("bound every container type") {
    val depth = 100_000
    intercept[TupsonException](("{\"a\":" * depth + "1" + "}" * depth).parseJson[Json])
    intercept[TupsonException](arrays(depth).parseJson[List[Json]])
    intercept[TupsonException](("""{"v":1,"kids":[""" * depth + """{"v":0}""" + "]}" * depth).parseJson[Tree])
    intercept[TupsonException](("""{"k":""" * depth + "{}" + "}" * depth).parseJson[Nested])
    intercept[TupsonException](
      ("""{"@type":"Node","next":""" * depth + """{"@type":"End"}""" + "}" * depth).parseJson[Chain]
    )
  }
}

object NestingSuite {
  case class Tree(v: Int, kids: List[Tree] = Nil) derives JsonRW
  case class Nested(k: Option[Nested] = None, more: Map[String, Nested] = Map.empty) derives JsonRW

  sealed trait Chain derives JsonRW
  case class Node(next: Chain) extends Chain
  case object End extends Chain
}
