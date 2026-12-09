package comparison

import java.time.{Instant, LocalDate}
import java.util.UUID

/** What a library did with one input. */
enum Outcome {
  case Accepted(value: String)
  case Rejected(message: String)
  case Crashed(error: String)
  case Unsupported
}

/** One row of a table: a label, what to run against each library, and when an outcome is a silently wrong value
  * (Some(reason)). Only cases with no reasonable debate get a verdict: lenient coercions like "1" to 1 are a design
  * choice, not a wrong value.
  */
final case class Case(
    group: String,
    label: String,
    input: String,
    run: Lib => Outcome,
    wrong: Outcome => Option[String] = _ => None
) {
  def mustReject(reason: String): Case = copy(wrong = {
    case Outcome.Accepted(value) => Some(s"$reason: $value")
    case _                       => None
  })

  /** If accepted, the value must be `expected`. */
  def ifAccepted(expected: String): Case = copy(wrong = {
    case Outcome.Accepted(value) if value != expected => Some(s"$label gave $value")
    case _                                            => None
  })

  /** If accepted, the value must not contain a null. */
  def noNull: Case = copy(wrong = {
    case Outcome.Accepted(value) if value.contains("null") => Some(s"$label gave $value")
    case _                                                 => None
  })
}

object Cases {
  private type Pick[A] = (lib: Lib) => Option[lib.Codec[A]]

  private def outcome(lib: Lib)(body: => Any): Outcome =
    try Outcome.Accepted(String.valueOf(body))
    catch {
      case error: Throwable if lib.isRejection(error) => Outcome.Rejected(Option(error.getMessage).getOrElse(""))
      case error: StackOverflowError                  => Outcome.Crashed("StackOverflowError")
      case error: Exception => Outcome.Crashed(s"${error.getClass.getName}: ${error.getMessage}")
    }

  /** Parses `json` as an A. */
  private def read[A](group: String, label: String, json: String)(pick: Pick[A]): Case =
    Case(group, label, json, lib => pick(lib).fold(Outcome.Unsupported)(codec => outcome(lib)(lib.read(json, codec))))

  /** Writes `value` as JSON. */
  private def write[A](group: String, label: String, value: A)(pick: Pick[A]): Case =
    Case(
      group,
      label,
      value.toString,
      lib => pick(lib).fold(Outcome.Unsupported)(codec => outcome(lib)(lib.write(value, codec)))
    )

  /** Writes `value` with the library's own encoding, changes that JSON with `change`, and parses it back. Tests input
    * mistakes against each library's own format, whatever it is. `change` returns None when the mistake doesn't apply
    * to that format.
    */
  private def mutate[A](group: String, label: String, value: A, description: String)(change: String => Option[String])(
      pick: Pick[A]
  ): Case =
    Case(
      group,
      label,
      description,
      lib =>
        pick(lib).fold(Outcome.Unsupported) { codec =>
          change(lib.write(value, codec)) match {
            case Some(json) =>
              outcome(lib)(lib.read(json, codec)) match {
                case Outcome.Accepted(v) => Outcome.Accepted(s"$v (from $json)")
                case other               => other
              }
            case None => Outcome.Unsupported
          }
        }
    )

  /** Writes `value` and reads it back: it must come back equal. */
  private def roundTrip[A](group: String, label: String, value: A)(pick: Pick[A]): Case =
    Case(
      group,
      label,
      value.toString,
      lib =>
        pick(lib).fold(Outcome.Unsupported) { codec =>
          outcome(lib) {
            val json = lib.write(value, codec)
            s"${lib.read(json, codec)} (via $json)"
          }
        },
      {
        case Outcome.Accepted(v) if !v.startsWith(s"$value (via ") => Some(s"$label came back as $v")
        case _                                                    => None
      }
    )

  private val uuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174000")

  val writing: List[Case] = List(
    write("Writing", "case class", User("Amira", 30))(_.user),
    write("Writing", "None field", Profile("Amira", None))(_.profile),
    write("Writing", "fields equal to their defaults", Settings())(_.settings),
    write("Writing", "Scala 3 enum", Color.DarkBlue)(_.color),
    write("Writing", "sealed trait case class", Cat("Tom"): Pet)(_.pet),
    write("Writing", "sealed trait case object", Fish: Pet)(_.pet),
    write(
      "Writing",
      "UUID, Instant, LocalDate",
      Event(uuid, Instant.parse("2024-01-02T03:04:05Z"), LocalDate.of(2024, 1, 2))
    )(
      _.event
    ),
    write("Writing", "Long.MaxValue, BigDecimal", Amounts(Long.MaxValue, BigDecimal("0.1000000000000000000001")))(
      _.amounts
    ),
    write("Writing", "Map", Map("a" -> 1, "b" -> 2))(_.intMap),
    roundTrip("Writing", "None for field with Some default, round trip", Server("localhost", None))(_.server)
  )

  val fields: List[Case] = List(
    read("Fields", "valid", """{"name":"Amira","age":30}""")(_.user),
    read("Fields", "extra field", """{"name":"Amira","age":30,"admin":true}""")(_.user),
    read("Fields", "missing field", """{"name":"Amira"}""")(_.user).mustReject("missing field accepted"),
    read("Fields", "all fields missing", "{}")(_.user).mustReject("missing fields accepted"),
    read("Fields", "key in wrong case", """{"Name":"Amira","age":30}""")(_.user).mustReject("missing field accepted"),
    read("Fields", "duplicate key", """{"name":"Amira","name":"Mia","age":30}""")(_.user),
    read("Fields", "null for String", """{"name":null,"age":30}""")(_.user).noNull,
    read("Fields", "Option missing", """{"name":"Amira"}""")(_.profile),
    read("Fields", "Option null", """{"name":"Amira","nick":null}""")(_.profile),
    read("Fields", "fields with defaults missing", "{}")(_.settings),
    read("Fields", "null for field with default", """{"role":null}""")(_.settings).noNull,
    read("Fields", "error in nested object", """{"lead":{"name":"Amira","age":"30"},"members":[]}""")(_.team),
    read("Fields", "errors in two list items", """[{"name":"Amira","age":"30"},{"age":31}]""")(_.users)
  )

  val values: List[Case] = List(
    read("Values", "Int as string", "\"1\"")(_.int),
    read("Values", "Int as 1.0", "1.0")(_.int),
    read("Values", "Int as 1e2", "1e2")(_.int).ifAccepted("100"),
    read("Values", "Int overflow", "3000000000")(_.int).mustReject("Int overflow wrapped around"),
    read("Values", "Long above 2^53", "9007199254740993")(_.long).ifAccepted("9007199254740993"),
    read("Values", "String as number", "1")(_.string),
    read("Values", "BigDecimal with 22 digits", """{"count":1,"price":0.1000000000000000000001}""")(_.amounts)
      .ifAccepted("Amounts(1,0.1000000000000000000001)"),
    read("Values", "UUID, malformed", "\"123e4567\"")(_.uuid),
    read("Values", "Instant without zone", "\"2024-01-02T03:04:05\"")(_.instant),
    read("Values", "Instant as epoch millis", "1704164645000")(_.instant),
    read("Values", "LocalDate, day 30 of February", "\"2024-02-30\"")(_.localDate),
    read("Values", "null for Int in list", "[1,null,3]")(_.ints).noNull
  )

  private val tagFirst = """^\{("[^"]+":"[^"]*Cat"),(.+)\}$""".r
  private val tagLast = """^\{(.+),("[^"]+":"[^"]*Cat")\}$""".r

  val sums: List[Case] = List(
    mutate("Enums and sealed traits", "enum value in wrong case", Color.DarkBlue, "DarkBlue as darkblue")(json =>
      Option.when(json.contains("DarkBlue"))(json.replace("DarkBlue", "darkblue"))
    )(_.color),
    mutate("Enums and sealed traits", "unknown enum value", Color.DarkBlue, "DarkBlue as Green")(json =>
      Option.when(json.contains("DarkBlue"))(json.replace("DarkBlue", "Green"))
    )(_.color).mustReject("unknown enum value accepted"),
    mutate("Enums and sealed traits", "unknown type tag", Cat("Tom"): Pet, "Cat as Cow")(json =>
      Option.when(json.contains("Cat"))(json.replace("Cat", "Cow"))
    )(_.pet).mustReject("unknown type tag accepted"),
    mutate("Enums and sealed traits", "type tag at the other end", Cat("Tom"): Pet, "tag moved to the other end")(
      json =>
        json match {
          case tagFirst(tag, rest) => Some(s"{$rest,$tag}")
          case tagLast(rest, tag)  => Some(s"{$tag,$rest}")
          case _                   => None
        }
    )(_.pet)
  )

  val syntax: List[Case] = List(
    read("Invalid JSON", "trailing comma", """{"name":"Amira","age":30,}""")(_.user)
      .mustReject("invalid JSON accepted"),
    read("Invalid JSON", "single quotes", """{'name':'Amira','age':30}""")(_.user).mustReject("invalid JSON accepted"),
    read("Invalid JSON", "comment", """{"name":"Amira", /* admin */ "age":30}""")(_.user)
      .mustReject("invalid JSON accepted"),
    read("Invalid JSON", "truncated", """{"name":"Amira","age":""")(_.user).mustReject("invalid JSON accepted"),
    read("Invalid JSON", "trailing garbage", """{"name":"Amira","age":30} x""")(_.user)
      .mustReject("invalid JSON accepted"),
    read("Invalid JSON", "empty input", "")(_.user).mustReject("invalid JSON accepted"),
    read("Invalid JSON", "UTF-8 byte order mark", "\uFEFF{\"name\":\"Amira\",\"age\":30}")(_.user),
    read("Invalid JSON", "NaN", "NaN")(_.int).mustReject("invalid JSON accepted")
  )

  val all: List[Case] = writing ++ fields ++ values ++ sums ++ syntax
}
