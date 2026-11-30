import java.io.{ByteArrayInputStream, ByteArrayOutputStream}
import ba.sake.tupson.{*, given}

case class LogEntry(level: String, message: String) derives JsonRW

@main def streaming: Unit = {
  // Any Iterator/Iterable is written one value at a time, without building the whole JSON string.
  val entries = Iterator.tabulate(3)(i => LogEntry("INFO", s"event $i"))

  val ndjson = new ByteArrayOutputStream()
  entries.writeJsonLines(ndjson)
  println(ndjson.toString("UTF-8"))
  // {"level":"INFO","message":"event 0"}
  // {"level":"INFO","message":"event 1"}
  // {"level":"INFO","message":"event 2"}

  // Read NDJSON lazily: memory use is bounded by the largest single value.
  val lines = new ByteArrayInputStream(ndjson.toByteArray).parseJsonLines[LogEntry]
  try lines.foreach(println)
  finally lines.close()

  // The same works for one big top-level JSON array.
  val array = new ByteArrayOutputStream()
  List(LogEntry("WARN", "disk"), LogEntry("ERROR", "boom")).writeJsonArray(array)
  println(array.toString("UTF-8"))
  // [{"level":"WARN","message":"disk"},{"level":"ERROR","message":"boom"}]

  val parsed = new ByteArrayInputStream(array.toByteArray).parseJsonArray[LogEntry]
  println(parsed.map(_.level).toList)
  // List(WARN, ERROR)

  // Use `results` to keep going past invalid values, instead of throwing on the first one.
  val messy = "{\"level\":\"INFO\",\"message\":\"ok\"}\n{\"level\":1}\n{\"level\":\"INFO\",\"message\":\"ok again\"}\n"
  new ByteArrayInputStream(messy.getBytes("UTF-8")).parseJsonLines[LogEntry].results.foreach {
    case Right(entry) => println(s"ok: $entry")
    case Left(error)  => println(s"skipped: ${error.getMessage}")
  }
  // ok: LogEntry(INFO,ok)
  // skipped: Key '$[1].level' with value '1' should be String but it is Number; Key '$[1].message' is missing
  // ok: LogEntry(INFO,ok again)
}
