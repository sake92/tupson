package comparison.benchmarks

import java.time.{Instant, LocalDate}
import java.util.UUID
import java.util.concurrent.TimeUnit
import comparison.*
import microbench.*

/** Reading and writing one payload, through a library's adapter in `comparison`. */
trait Op {
  def read(): AnyRef
  def write(): AnyRef
}

object Op {
  private val amira = User("Amira", 30)

  /** Each library reads JSON it wrote itself, so a sealed trait is in each library's own form. */
  def apply(lib: Lib, scenario: String): Op = scenario match {
    case "user"  => op(lib, scenario)(lib.user, amira)
    case "team"  => op(lib, scenario)(lib.team, Team(amira, List.tabulate(10)(i => User(s"Member $i", 20 + i))))
    case "users" => op(lib, scenario)(lib.users, List.tabulate(1000)(i => User(s"User $i", i % 100)))
    case "event" =>
      val event = Event(
        UUID.fromString("123e4567-e89b-12d3-a456-426614174000"),
        Instant.parse("2024-01-02T03:04:05Z"),
        LocalDate.parse("2024-01-02")
      )
      op(lib, scenario)(lib.event, event)
    case "pet" => op(lib, scenario)(lib.pet, Dog("Rex", good = true))
    case other => throw new IllegalArgumentException(s"Unknown scenario $other")
  }

  private def op[A <: AnyRef](lib: Lib, scenario: String)(codec: Option[lib.Codec[A]], value: A): Op =
    codec match {
      case None        => throw new IllegalArgumentException(s"${lib.name} has no codec for $scenario out of the box")
      case Some(codec) =>
        val json = lib.write(value, codec)
        require(lib.read(json, codec) == value, s"${lib.name} doesn't read back its own $scenario: $json")
        new Op {
          def read(): AnyRef = lib.read(json, codec)
          def write(): AnyRef = lib.write(value, codec)
        }
    }
}

/** A library and scenario chosen by name, read and written. */
abstract class LibBenchmark {
  def lib: String
  def scenario: String

  private var op: Op = null

  @Setup
  def setup(): Unit = {
    val library = allLibs.find(_.name == lib).getOrElse(throw new IllegalArgumentException(s"Unknown library $lib"))
    op = Op(library, scenario)
  }

  @Benchmark
  def read(): AnyRef = op.read()

  @Benchmark
  def write(): AnyRef = op.write()
}

@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
@State(Scope.Thread)
class ComparisonBenchmark extends LibBenchmark {
  @Param(Array("Tupson", "circe", "jsoniter-scala", "upickle", "zio-json", "play-json"))
  var lib: String = ""

  @Param(Array("user", "team", "users", "pet"))
  var scenario: String = ""
}

/** UUID, Instant and LocalDate. upickle has no Instant or LocalDate codec out of the box, so it is left out. */
@BenchmarkMode(Array(Mode.AverageTime))
@OutputTimeUnit(TimeUnit.MICROSECONDS)
@Warmup(iterations = 5, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(2)
@State(Scope.Thread)
class ComparisonTimeBenchmark extends LibBenchmark {
  @Param(Array("Tupson", "circe", "jsoniter-scala", "zio-json", "play-json"))
  var lib: String = ""

  @Param(Array("event"))
  var scenario: String = ""
}
