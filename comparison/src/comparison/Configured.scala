package comparison

import scala.util.{Failure, Success, Try}

/** An everyday need that takes a setting: an annotation, a config value or a one-line codec. Each library shows how it
  * does it in its own `*Configured` object, with its own models, and the case runs it: a library passes only if `passes`
  * holds for what it produced.
  */
enum UseCase(val label: String, val scenario: String, val passes: String => Boolean) {
  case RenameField
      extends UseCase(
        "Rename one field",
        "`Account(userName)` as `{\"user_name\":...}`",
        _ == """{"user_name":"Amira"}"""
      )
  case SnakeCase
      extends UseCase(
        "All fields in snake_case",
        "`Person(firstName, homeTown)` as `first_name`, `home_town`",
        _ == """{"first_name":"Amira","home_town":"Mostar"}"""
      )
  case DiscriminatorName
      extends UseCase(
        "Custom type tag field",
        "sealed trait tagged with `\"kind\"`",
        json => json.contains("\"kind\":") && !Check.failed(json)
      )
  case RenameCase
      extends UseCase(
        "Rename an enum case",
        "`Level.VeryHigh` as `very-high`",
        json => json.contains("very-high") && !json.contains("VeryHigh") && !Check.failed(json)
      )
  case OldFieldName
      extends UseCase(
        "Read an old field name",
        "`Member(fullName)` from `{\"name\":...}` too",
        _ == "Member(Amira), Member(Amira)"
      )
  case OldCaseName
      extends UseCase(
        "Read an old enum case name",
        "`Size.Large` from `Big` too",
        _ == "Large"
      )
  case Fallback
      extends UseCase(
        "Fallback for an unknown enum case",
        "`Status.Gone` read as `Status.Unknown`",
        _ == "Unknown"
      )
  case DropNone
      extends UseCase(
        "Leave out `None` fields",
        "`Profile(name, None)` as `{\"name\":...}`",
        _ == """{"name":"Amira"}"""
      )
  case RejectUnknown
      extends UseCase(
        "Reject unknown fields",
        "`{\"name\":...,\"admin\":true}` is an error",
        _ == "rejected"
      )
  case Flatten
      extends UseCase(
        "Flatten a nested case class",
        "`Order(id, Address(city))` as `{\"id\":...,\"city\":...}`",
        _ == """{"id":1,"city":"Mostar"}"""
      )
  case KeepUnknown
      extends UseCase(
        "Keep unknown fields",
        "`{\"id\":1,\"extra\":true}` read and written back whole",
        _ == """{"id":1,"extra":true}"""
      )
  case MissingVsNull
      extends UseCase(
        "Tell a missing field from `null`",
        "`{}` and `{\"nick\":null}` read differently",
        out => out.split(", ").toList.distinct.size == 2 && !out.contains("rejected")
      )
  case ValueClass
      extends UseCase(
        "Wrapper type as its bare value",
        "`Item(ItemId(7))` as `{\"id\":7}`",
        _ == """{"id":7}"""
      )
}

/** How a library does a use case. */
enum Support {

  /** `setting` is what the user writes; `run` does the use case and reports what came out. */
  case Yes(setting: String, run: () => String)
  case No(note: String = "")
}

/** The checks the `*Configured` objects run, so every library reports the same way. */
object Check {
  private val readBack = ", read back as "

  def failed(observed: String): Boolean = observed.contains(readBack)

  /** Writes `value` and reads it back: the JSON, plus what came back if it isn't `value`. */
  def roundTrip[A](value: A)(write: A => String, read: String => A): String = {
    val json = write(value)
    val back = read(json)
    if back == value then json else s"$json$readBack$back"
  }

  /** Reads each JSON: what came out, or `rejected`. */
  def reads[A](jsons: String*)(read: String => A): String =
    jsons.map(json => Try(read(json)).fold(_ => "rejected", String.valueOf)).mkString(", ")

  /** Writes `value`, renames `from` to `to` in the JSON (in the library's own format), and reads it. */
  def renamed[A](value: A, from: String, to: String)(write: A => String, read: String => A): String =
    reads(write(value).replace(from, to))(read)

  /** Reads `json` and writes it back. */
  def rewrite[A](json: String)(write: A => String, read: String => A): String = write(read(json))

  def run(support: Support): (Support, Try[String]) = support -> (support match {
    case Support.Yes(_, run) => Try(run())
    case Support.No(_)       => Success("")
  })

  /** One table cell. */
  def cell(useCase: UseCase, support: Support, result: Try[String]): String = (support, result) match {
    case (Support.No(""), _)                                        => "❌"
    case (Support.No(note), _)                                      => s"❌ $note"
    case (Support.Yes(setting, _), Success(out)) if useCase.passes(out) => s"✅ $setting"
    case (Support.Yes(setting, _), Success(out)) => s"⚠️ $setting gave `${out.replace("|", "\\|")}`"
    case (Support.Yes(setting, _), Failure(e))   => s"💥 $setting: ${e.getClass.getSimpleName}"
  }
}
