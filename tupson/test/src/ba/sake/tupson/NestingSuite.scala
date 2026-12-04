package ba.sake.tupson

// Decoding and encoding recurse once per nesting level: deep values must fail cleanly, not overflow the stack.
class NestingSuite extends munit.FunSuite {
  import NestingSuite.*

  private def arrays(depth: Int) = "[" * depth + "]" * depth

  test("accept nesting up to the limit") {
    // The innermost array has no elements, so `depth` arrays enter `depth - 1` indexes.
    arrays(TupsonReader.maxDepth + 1).parseJson[Json]
    assertEquals(arrays(TupsonReader.maxDepth).parseJson[Json].toJson(), arrays(TupsonReader.maxDepth))
  }

  test("write nesting up to the limit") {
    // Each level is two containers (the object and its `kids` array): 512 in all, the innermost array empty.
    val tree = (1 until TupsonReader.maxDepth / 2).foldLeft(Tree(0))((kid, v) => Tree(v, List(kid)))
    val json = tree.toJson()
    assertEquals(json.parseJson[Tree], tree)
    assert(json.length > 0)
  }

  test("reject writing past the limit with a TupsonException") {
    val deep =
      (0 until TupsonReader.maxDepth).foldLeft[Json](Json.Arr(Vector.empty))((inner, _) => Json.Arr(Vector(inner)))
    val error = intercept[TupsonException](deep.toJson())
    assertEquals(error.getMessage, "Cannot write JSON nested deeper than 512 levels")
  }

  test("bound writing every container type") {
    val depth = 100_000
    def nest[A](leaf: A)(wrap: A => A): A = (0 until depth).foldLeft(leaf)((inner, _) => wrap(inner))
    val out = java.io.ByteArrayOutputStream()
    intercept[TupsonException](nest(Tree(0))(t => Tree(1, List(t))).toJson())
    intercept[TupsonException](nest(Nested())(n => Nested(more = Map("m" -> n))).toJson(sort = true))
    intercept[TupsonException](nest(Nested())(n => Nested(k = Some(n))).writeJson(out))
    intercept[TupsonException](nest[Chain](End)(Node(_)).toJson())
    intercept[TupsonException](
      nest[Json](Json.Null)(j => Json.Obj(scala.collection.immutable.VectorMap("a" -> j))).toJson()
    )
    intercept[TupsonException](nest[Json](Json.Null)(j => Json.Arr(Vector(j))).toJson())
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
