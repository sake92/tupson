package ba.sake.tupson.config

import com.typesafe.config.*
import ba.sake.tupson.{*, given}

extension (config: Config) {
  def parseConfig[T: JsonRW]: T =
    ConfigUtils.parse(config)
}

private[tupson] object ConfigUtils {

  def parse[T](config: Config)(using rw: JsonRW[T]): T =
    val configJsonString = config
      .root()
      .render(
        ConfigRenderOptions.concise().setJson(true)
      )
    val json = configJsonString.parseJson[Json]
    adapt(json).toJson().parseJson[T]

  // A value set through a system property or env var always arrives as a string, since config can't tell
  // whether it was meant as a number. Turn strings that look like numbers back into numbers.
  private def adapt(json: Json): Json = json match
    case Json.Str(s) =>
      s.toLongOption
        .map(_.toString)
        .orElse(s.toDoubleOption.filter(_.isFinite).map(_.toString))
        .fold(json)(Json.Num(_))
    case Json.Arr(vs) => Json.Arr(vs.map(adapt))
    case Json.Obj(vs) => Json.Obj(vs.map((k, v) => k -> adapt(v)))
    case _            => json
}
