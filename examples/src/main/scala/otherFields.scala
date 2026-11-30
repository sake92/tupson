import ba.sake.tupson.{*, given}

// We only care about `theme`, but the settings file has many more keys,
// some written by newer versions of the app.
case class Settings(
    theme: String,
    @other rest: Map[String, Json]
) derives JsonRW

@main def otherFields: Unit = {
  val stored = """{"theme":"light","fontSize":14,"plugins":["git"],"beta":{"newEditor":true}}"""

  val settings = stored.parseJson[Settings]
  println(settings.rest.keys.mkString(", "))
  // fontSize, plugins, beta

  // Change what we know, write everything back: unknown keys survive the round trip.
  println(settings.copy(theme = "dark").toJson())
  // {"theme":"dark","fontSize":14,"plugins":["git"],"beta":{"newEditor":true}}

  // Or be strict, and reject keys you don't expect.
  val unexpected = settings.rest.keySet -- Set("fontSize", "plugins")
  if unexpected.nonEmpty then println(s"Unknown settings: ${unexpected.mkString(", ")}")
  // Unknown settings: beta
}
