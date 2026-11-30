import ba.sake.tupson.{*, given}

case class Paging(page: Int, total: Long) derives JsonRW
case class BookPage(titles: List[String], @flatten paging: Paging) derives JsonRW

@main def flatten: Unit = {
  val json = BookPage(List("Dune"), Paging(1, 41)).toJson()
  println(json) // {"titles":["Dune"],"page":1,"total":41}
  println(json.parseJson[BookPage]) // BookPage(List(Dune),Paging(1,41))
}
