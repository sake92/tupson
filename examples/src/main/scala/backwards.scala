import ba.sake.tupson.{*, given}

@main def backwards: Unit = {
  // Adding a field: Option, or a default.
  val oldConfigJson = ConfigV1("http://example.com").toJson()
  println(oldConfigJson.parseJson[ConfigV2]) // ConfigV2(http://example.com,None)
  println(oldConfigJson.parseJson[ConfigV3]) // ConfigV3(http://example.com,1234)

  // Renaming a field or a case: the old names in @aliases.
  println("""{"userName":"ada"}""".parseJson[Account]) // Account(ada)
  println("""{"@type":"Circle","r":1.5}""".parseJson[Figure]) // Round(1.5)

  // Cases from a newer producer: a @fallback case.
  val unknown = """{"@type":"Triangle","a":3}""".parseJson[Figure]
  println(unknown) // OtherFigure(Triangle,VectorMap(a -> Num(3)))
  println(unknown.toJson()) // {"@type":"Triangle","a":3}

  // A breaking change of shape: read either version, migrate the old one.
  val old = """{"host":"example.com","port":80}""".parseJson[ServerV2 | ServerV1]
  println(migrate(old)) // ServerV2(http://example.com:80)
  val current = """{"url":"http://example.com:8080"}""".parseJson[ServerV2 | ServerV1]
  println(migrate(current)) // ServerV2(http://example.com:8080)
}

case class ConfigV1(url: String) derives JsonRW

case class ConfigV2(url: String, port: Option[Int]) derives JsonRW

case class ConfigV3(url: String, port: Int = 1234) derives JsonRW

case class Account(@aliases("userName") username: String) derives JsonRW

sealed trait Figure derives JsonRW
@aliases("Circle") case class Round(r: Double) extends Figure
@fallback case class OtherFigure(`@type`: String, @other rest: Map[String, Json]) extends Figure

case class ServerV1(host: String, port: Int) derives JsonRW
case class ServerV2(url: String) derives JsonRW

// Parsing ServerV2 | ServerV1 tries ServerV2 first, then ServerV1.
def migrate(server: ServerV2 | ServerV1): ServerV2 = server match {
  case current: ServerV2    => current
  case ServerV1(host, port) => ServerV2(s"http://$host:$port")
}
