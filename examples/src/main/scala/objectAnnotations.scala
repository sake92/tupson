import ba.sake.tupson.{*, given}

case class Audit(createdBy: String, version: Int = 1) derives JsonRW

case class Document(
    id: String,
    @flatten audit: Audit, // fields of Audit appear directly in Document's JSON object
    @other extra: Map[String, Json] = Map.empty // every unknown key ends up here
) derives JsonRW

@main def objectAnnotations: Unit = {
  val json = """{"id":"doc-1","createdBy":"ada","version":2,"color":"blue","tags":["a","b"]}"""
  val doc = json.parseJson[Document]
  println(doc)
  // Document(doc-1,Audit(ada,2),VectorMap(color -> Str(blue), tags -> Arr(Vector(Str(a), Str(b)))))

  println(doc.toJson())
  // {"id":"doc-1","createdBy":"ada","version":2,"color":"blue","tags":["a","b"]}
}
