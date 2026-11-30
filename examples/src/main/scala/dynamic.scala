import scala.collection.immutable.VectorMap
import ba.sake.tupson.{*, given}

case class Event(kind: String, payload: Json) derives JsonRW

@main def dynamic: Unit = {
  val event = """{"kind":"click","payload":{"x":10,"y":20.5,"tags":["a"],"meta":null}}""".parseJson[Event]
  println(event.payload)
  // Obj(VectorMap(x -> Num(10), y -> Num(20.5), tags -> Arr(Vector(Str(a))), meta -> Null))

  event.payload match {
    case Json.Obj(fields) => println(fields.keys.mkString(", ")) // x, y, tags, meta
    case _                => println("not an object")
  }

  // Build JSON by hand. Numbers keep their exact textual form.
  // Type it as `Json`: there is a codec for `Json`, not for each case like `Json.Obj`.
  val built: Json = Json.Obj(VectorMap("id" -> Json.Num("12345678901234567890"), "ok" -> Json.Bool(true)))
  println(built.toJson()) // {"id":12345678901234567890,"ok":true}

  // Parse any JSON document without a schema.
  println("[1, \"two\", false]".parseJson[Json]) // Arr(Vector(Num(1), Str(two), Bool(false)))
}
