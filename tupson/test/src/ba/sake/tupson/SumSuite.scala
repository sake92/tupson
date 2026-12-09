package ba.sake.tupson

import ProductFixtures.*
import SumFixtures.*

class SumSuite extends munit.FunSuite {
  import SumSuite.*

  test("read a tagged subtype with the discriminator first or last") {
    val first = """{"@type":"Created","name":"backup","!id":42}"""
    val last = """{"name":"backup","!id":42,"@type":"Created"}"""
    val value: Event = Created("backup", 42)
    assertEquals(first.parseJson[Event], value)
    assertEquals(last.parseJson[Event], value)

    val deleted: Event = Deleted(42)
    assertEquals("""{"id":42,"@type":"Deleted"}""".parseJson[Event], deleted)
    assertEquals(deleted.toJson(), """{"@type":"Deleted","id":42}""")
  }

  test("write the tag first, also when sorting the other keys") {
    val value: Event = Created("backup", 42)
    assertEquals(value.toJson(), """{"@type":"Created","name":"backup","!id":42}""")
    assertEquals(value.toJson(sort = true), """{"@type":"Created","!id":42,"name":"backup"}""")
  }

  test("round-trip a case object as a tag-only object") {
    val input = """{"@type":"Stopped"}"""
    val value: Event = Stopped
    assertEquals(value.toJson(), input)
    assertEquals(value.toJson(sort = true), input)
    assert(input.parseJson[Event] eq Stopped)
    assert("""{"extra":[1,2],"@type":"Stopped"}""".parseJson[Event] eq Stopped)

    interceptMessage[TupsonException]("$.@type: duplicate key") {
      """{"@type":"Stopped","@type":"Stopped"}""".parseJson[Event]
    }
  }

  test("report subtype field errors at their original paths") {
    val error = intercept[ParsingException] {
      """{"event":{"name":false,"@type":"Created"}}""".parseJson[Envelope]
    }
    assertEquals(
      error.errors,
      Seq(
        ParseError("$.event.name", "expected String, got false", Some("false")),
        ParseError("$.event.!id", "missing")
      )
    )
  }

  test("report missing, invalid, and unknown discriminator values") {
    val missing = intercept[ParsingException]("""{"id":42}""".parseJson[Event])
    assertEquals(missing.errors, Seq(ParseError("$.@type", "missing")))

    val invalid = intercept[ParsingException]("""{"@type":null,"id":42}""".parseJson[Event])
    assertEquals(invalid.errors, Seq(ParseError("$.@type", "expected String, got null", Some("null"))))

    val unknown = intercept[ParsingException]("""{"@type":"Other","id":42}""".parseJson[Event])
    assertEquals(
      unknown.errors,
      Seq(ParseError("$.@type", "expected one of \"Created\", \"Deleted\", \"Stopped\", got \"Other\"", Some("\"Other\"")))
    )
    interceptInvalidJson {
      """{"@type":"Other","id":[1,]}""".parseJson[Event]
    }
  }

  test("reject repeated discriminators regardless of their values") {
    Seq(
      """{"@type":"Deleted","id":42,"@type":"Deleted"}""",
      """{"@type":"Deleted","id":42,"@type":"Created"}""",
      """{"@type":null,"id":42,"@type":"Deleted"}"""
    ).foreach { input =>
      interceptMessage[TupsonException]("$.@type: duplicate key") {
        input.parseJson[Event]
      }
    }
  }

  test("read and write a custom discriminator") {
    val value: Command = Start("backup")
    val first = """{"kind":"Start","job":"backup"}"""
    val last = """{"job":"backup","kind":"Start"}"""
    assertEquals(first.parseJson[Command], value)
    assertEquals(last.parseJson[Command], value)
    assertEquals(value.toJson(), first)
    assertEquals(value.toJson(sort = true), first)

    val missing = intercept[ParsingException]("""{"@type":"Start","job":"backup"}""".parseJson[Command])
    assertEquals(missing.errors, Seq(ParseError("$.kind", "missing")))

    interceptMessage[TupsonException]("$.kind: duplicate key") {
      """{"kind":"Start","job":"backup","kind":"Stop"}""".parseJson[Command]
    }
  }

  test("reject a custom discriminator that conflicts with a subtype field") {
    val errors = compileErrors("""
      @discriminator("kind")
      sealed trait Action derives JsonRW
      case class Run(kind: String) extends Action
    """)
    assert(errors.contains("Discriminator 'kind' conflicts with a field"), errors)
  }

  test("round-trip a recursive tagged sum with late tags at each level") {
    val leaf = """{"value":7,"@type":"Leaf"}"""
    val branch = s"""{"children":[$leaf],"@type":"Branch"}"""
    val input = s"""{"children":[$branch,$leaf],"@type":"Branch"}"""
    val tree: Tree = Branch(List(Branch(List(Leaf(7))), Leaf(7)))

    assertEquals(input.parseJson[Tree], tree)
    assertEquals(tree.toJson().parseJson[Tree], tree)
  }

  test("report indexed paths for errors inside recursive tagged sums") {
    val leaf = """{"value":false,"@type":"Leaf"}"""
    val branch = s"""{"children":[$leaf],"@type":"Branch"}"""
    val input = s"""{"children":[$branch],"@type":"Branch"}"""

    val error = intercept[ParsingException](input.parseJson[Tree])
    assertEquals(
      error.errors,
      Seq(ParseError("$.children[0].children[0].value", "expected Int, got false", Some("false")))
    )
  }

  test("use the type parameter's codec in generic tagged sums") {
    val number: Result[Int] = Success(42)
    val text: Result[String] = Success("backup")
    val numberJson = """{"@type":"Success","value":42}"""
    val textJson = """{"@type":"Success","value":"backup"}"""
    assertEquals(number.toJson(), numberJson)
    assertEquals(text.toJson(), textJson)
    assertEquals(numberJson.parseJson[Result[Int]], number)
    assertEquals(textJson.parseJson[Result[String]], text)

    val failure: Result[Int] = Failure("unavailable")
    val failureJson = """{"@type":"Failure","message":"unavailable"}"""
    assertEquals(failure.toJson(), failureJson)
    assertEquals(failureJson.parseJson[Result[Int]], failure)
    assertEquals(failureJson.parseJson[Result[String]], Failure("unavailable"))

    val mismatch = intercept[ParsingException](numberJson.parseJson[Result[String]])
    assertEquals(mismatch.errors, Seq(ParseError("$.value", "expected String, got 42", Some("42"))))
  }

  test("round-trip singleton enum cases as strings") {
    assertEquals(Status.Ready.toJson(), "\"Ready\"")
    assertEquals("\"Ready\"".parseJson[Status], Status.Ready)
    assertEquals("\"\\u0052eady\"".parseJson[Status], Status.Ready)
    assertEquals("\"Failed\"".parseJson[Status].toJson(), "\"Failed\"")

    assertEquals(Color.Green.toJson(), "\"Green\"")
    assertEquals("\"Green\"".parseJson[Color], Color.Green)
  }

  test("preserve enum errors for unknown names and wrong JSON types") {
    val unknown = intercept[ParsingException]("\"Other\"".parseJson[Status])
    assertEquals(unknown.errors, Seq(ParseError("$", "expected one of \"Ready\", \"Failed\", got \"Other\"", Some("\"Other\""))))

    val nested = intercept[ParsingException]("""{"status":"Other"}""".parseJson[Response])
    assertEquals(nested.errors, Seq(ParseError("$.status", "expected one of \"Ready\", \"Failed\", got \"Other\"", Some("\"Other\""))))

    val error = intercept[ParsingException]("""{"status":false}""".parseJson[Response])
    assertEquals(error.errors, Seq(ParseError("$.status", "expected String, got false", Some("false"))))
  }

  test("round-trip both singleton and payload cases of a mixed enum as tagged objects") {
    val idle: JobState = JobState.Idle
    val running: JobState = JobState.Running("backup", 2)
    val idleJson = """{"@type":"Idle"}"""
    val runningJson = """{"@type":"Running","job":"backup","attempt":2}"""
    assertEquals(idle.toJson(), idleJson)
    assert(idleJson.parseJson[JobState] eq JobState.Idle)
    assertEquals(running.toJson(), runningJson)
    assertEquals(runningJson.parseJson[JobState], running)
    assertEquals("""{"job":"backup","@type":"Running"}""".parseJson[JobState], JobState.Running("backup"))

    val error = intercept[ParsingException] {
      """{"job":false,"@type":"Running"}""".parseJson[JobState]
    }
    assertEquals(error.errors, Seq(ParseError("$.job", "expected String, got false", Some("false"))))
  }

  test("apply a custom discriminator to enum cases with payloads") {
    val value: Keyed = Keyed.Entry(42)
    val json = """{"kind":"Entry","id":42}"""
    assertEquals(value.toJson(), json)
    assertEquals(json.parseJson[Keyed], value)
  }

  test("parse sealed trait hierarchy") {
    import seal.*
    assertEquals(
      """{"str":"str","@type":"SealedCase1","integer":123}""".parseJson[SealedBase],
      SealedCase1("str", 123)
    )
  }

  test("write sealed trait hierarchy") {
    import seal.*
    val s1: SealedBase = SealedCase1("str", 123)
    assertEquals(
      s1.toJson(spaces = 0).parseJson[Json],
      """{"str":"str","@type":"SealedCase1","integer":123}""".parseJson[Json]
    )
    val s2: SealedBase = SealedCase2
    assertEquals(
      s2.toJson(spaces = 0),
      """{"@type":"SealedCase2"}"""
    )
  }

  test("parse singleton enum from string") {
    import enums.*

    assertEquals(
      """ "Red" """.parseJson[Semaphore],
      Semaphore.Red
    )
    assertEquals(
      """ "Green" """.parseJson[Color],
      Color.Green
    )
    val unknown = intercept[ParsingException](""" "eeeeeee" """.parseJson[Color])
    assertEquals(unknown.errors, Seq(ParseError("$", "expected one of \"Red\", \"Green\", \"Blue\", got \"eeeeeee\"", Some("\"eeeeeee\""))))
  }

  test("parse enum ADT") {
    import enums.*

    assertEquals(
      """{"str":"str","@type":"Enum1Case","integer":123}""".parseJson[Enum1],
      Enum1.Enum1Case("str", Some(123))
    )
    assertEquals(
      """{"str":"str","@type":"Enum1Case","integer":null}""".parseJson[Enum1],
      Enum1.Enum1Case("str", None)
    )
    assertEquals(
      """{"@type":"eNum CaseD"}""".parseJson[Enum1],
      Enum1.`eNum CaseD`
    )
    val unknown = intercept[ParsingException](""" {"@type":"the-what"} """.parseJson[Enum1])
    assertEquals(
      unknown.errors,
      Seq(ParseError("$.@type", "expected one of \"Enum1Case\", \"Enum2Case\", \"eNum CaseD\", got \"the-what\"", Some("\"the-what\"")))
    )
  }

  test("parse annotated with discriminator") {
    import annotated.*

    assertEquals("""{ "tip":"A" }""".parseJson[Annot1], Annot1.A)
    assertEquals(
      """{ "tip":"B", "x": "abc" }""".parseJson[Annot1],
      Annot1.B("abc")
    )
    val unknown = intercept[ParsingException](""" {"tip":"the-what"} """.parseJson[Annot1])
    assertEquals(unknown.errors, Seq(ParseError("$.tip", "expected one of \"A\", \"B\", got \"the-what\"", Some("\"the-what\""))))
  }

  test("parse generic product and sum") {
    assertEquals("""{"value":1}""".parseJson[Gen[Int]], Gen(1))
    assertEquals("""{"gen":{"value":1}}""".parseJson[GenericBox[Int]], GenericBox(Gen(1)))
    assertEquals(
      """{"@type":"Const","value":1}""".parseJson[Expr[Int]],
      Const(1)
    )
    assertEquals(
      """{"@type":"Add","left":{"@type":"Const","value":1},"right":{"@type":"Const","value":2}}""".parseJson[Expr[Int]],
      Add(Const(1), Const(2))
    )

    // negative cases for discriminator
    val exMissing = intercept[ParsingException] {
      """{"value":1}""".parseJson[Expr[Int]]
    }
    assertEquals(
      exMissing.errors,
      Seq(ParseError("$.@type", "missing", None))
    )

    val unknown = intercept[ParsingException](""" {"@type":"the-what"} """.parseJson[Expr[Int]])
    assertEquals(unknown.errors, Seq(ParseError("$.@type", "expected one of \"Const\", \"Add\", got \"the-what\"", Some("\"the-what\""))))
  }

  test("parse generic nested path-aware errors") {
    val ex = intercept[ParsingException] {
      """{"gen":{"value":"x"}}""".parseJson[GenericBox[Int]]
    }
    assertEquals(
      ex.errors,
      Seq(ParseError("$.gen.value", "expected Int, got \"x\"", Some("\"x\"")))
    )

    val ex2 = intercept[ParsingException] {
      """{"@type":"Add","left":{"@type":"Const"},"right":{"@type":"Const","value":2}}""".parseJson[Expr[Int]]
    }
    assertEquals(
      ex2.errors,
      Seq(ParseError("$.left.value", "missing", None))
    )

    val ex3 = intercept[ParsingException] {
      """{"@type":"Add","left":{"@type":"Const","value":"x"},"right":{"@type":"Const","value":2}}"""
        .parseJson[Expr[Int]]
    }
    assertEquals(
      ex3.errors,
      Seq(ParseError("$.left.value", "expected Int, got \"x\"", Some("\"x\"")))
    )
  }

  test("write singleton enum as string") {
    import enums.*
    val s1 = Semaphore.Red
    assertEquals(
      s1.toJson(),
      """ "Red" """.trim
    )

    val c1 = Color.Green
    assertEquals(
      c1.toJson(),
      """ "Green" """.trim
    )
  }

  test("write enum ADT") {
    import enums.*
    val s1: Enum1 = Enum1.Enum1Case("str", Some(123))
    val s2: Enum1 = Enum1.Enum1Case("str", None)
    val s3: Enum1 = Enum1.`eNum CaseD`
    assertEquals(
      s1.toJson(spaces = 0).parseJson[Json],
      """{"str":"str","@type":"Enum1Case","integer":123}""".parseJson[Json]
    )
    assertEquals(
      s2.toJson(spaces = 0).parseJson[Json],
      """{"str":"str","@type":"Enum1Case","integer":null}""".parseJson[Json]
    )
    assertEquals(
      s3.toJson(spaces = 0),
      """{"@type":"eNum CaseD"}"""
    )
  }

  test("write annotated with discriminator") {
    import annotated.*
    val a1 = Annot1.A
    val a2 = Annot1.B("abc")
    assertEquals(a1.toJson(spaces = 0), """{"tip":"A"}""")
    assertEquals(
      a2.toJson(spaces = 0).parseJson[Json],
      """{"x":"abc","tip":"B"}""".parseJson[Json]
    )
  }

  test("write nested hierarchy like flat type name") {
    import enums.*

    val buried1 = inner.buried.Inside.Abc
    assertEquals(
      buried1.toJson(),
      """"Abc""""
    )
  }

  test("write generic product and sum") {
    assertEquals(Gen(1).toJson(spaces = 0).parseJson[Json], """{"value":1}""".parseJson[Json])
    assertEquals(GenericBox(Gen(1)).toJson(spaces = 0).parseJson[Json], """{"gen":{"value":1}}""".parseJson[Json])
    val e: Expr[Int] = Add(Const(1), Const(2))
    assertEquals(
      e.toJson(spaces = 0).parseJson[Json],
      """{"@type":"Add","left":{"@type":"Const","value":1},"right":{"@type":"Const","value":2}}""".parseJson[Json]
    )
  }

  test("write generic sum with generic payload") {
    val e: Expr[Gen[Int]] = Add(Const(Gen(1)), Const(Gen(2)))
    assertEquals(
      e.toJson(spaces = 0).parseJson[Json],
      """{"@type":"Add","left":{"@type":"Const","value":{"value":1}},"right":{"@type":"Const","value":{"value":2}}}"""
        .parseJson[Json]
    )
  }

  test("flatten nested sealed types into their leaf cases") {
    val circle: Shape = Circle(1)
    val square: Shape = Square(2)
    assertEquals(circle.toJson(), """{"@type":"Circle","r":1}""")
    assertEquals((Dot: Shape).toJson(), """{"@type":"Dot"}""")
    assertEquals(square.toJson(), """{"@type":"Square","side":2}""")
    assertEquals("""{"@type":"Circle","r":1}""".parseJson[Shape], circle)
    assertEquals("""{"side":2,"@type":"Square"}""".parseJson[Shape], square)
    assertEquals("""{"@type":"Dot"}""".parseJson[Shape], Dot)
    // The nested sealed types keep their own codecs.
    assertEquals("""{"@type":"Square","side":3}""".parseJson[Polygon], Square(3))

    val unknown = intercept[ParsingException]("""{"@type":"Round"}""".parseJson[Shape])
    assertEquals(unknown.errors.map(_.msg), Seq("expected one of \"Circle\", \"Square\", \"Triangle\", \"Dot\", got \"Round\""))
  }

  test("nested sealed types use the outer discriminator") {
    val value: Animal = Dog("rex")
    assertEquals(value.toJson(), """{"kind":"Dog","name":"rex"}""")
    assertEquals(value.toJson().parseJson[Animal], value)
  }

  test("a case reachable through two nested sealed types is one case") {
    val tesla: Vehicle = Tesla(500)
    assertEquals(tesla.toJson(), """{"@type":"Tesla","range":500}""")
    assertEquals(tesla.toJson().parseJson[Vehicle], tesla)
    assertEquals("""{"@type":"Bike","gears":21}""".parseJson[Vehicle], Bike(21))
    val unknown = intercept[ParsingException]("""{"@type":"Boat"}""".parseJson[Vehicle])
    assertEquals(unknown.errors.map(_.msg), Seq("expected one of \"Tesla\", \"Bike\", got \"Boat\""))
  }

  test("read case @aliases and write the Scala name") {
    val circle: Figure = Circle2(1)
    assertEquals(circle.toJson(), """{"@type":"Circle2","r":1}""")
    Seq("Circle2", "circle", "round").foreach { tag =>
      assertEquals(s"""{"@type":"$tag","r":1}""".parseJson[Figure], circle)
    }
    assert("""{"@type":"dot"}""".parseJson[Figure] eq Dot2)
    assertEquals((Dot2: Figure).toJson(), """{"@type":"Dot2"}""")
    // A case written with backticks has a JSON name that is no Scala identifier.
    val square: Figure = `square-2`(2)
    assertEquals(square.toJson(), """{"@type":"square-2","side":2}""")
    assertEquals("""{"@type":"Square2","side":2}""".parseJson[Figure], square)
    // Errors and suggestions name only the Scala names.
    val typo = intercept[ParsingException]("""{"@type":"Circel2"}""".parseJson[Figure])
    assertEquals(
      typo.errors.map(_.msg),
      Seq("expected one of \"Circle2\", \"Dot2\", \"square-2\", got \"Circel2\" (did you mean \"Circle2\"?)")
    )
  }

  test("case @aliases work with a custom discriminator and nested sealed types") {
    val value: Pet = Cat("tom")
    assertEquals(value.toJson(), """{"kind":"Cat","name":"tom"}""")
    assertEquals("""{"kind":"kitty","name":"tom"}""".parseJson[Pet], value)
  }

  test("@aliases on simple and parameterized enum cases") {
    assertEquals(Level.Warn.toJson(), "\"Warn\"")
    assertEquals("\"warning\"".parseJson[Level], Level.Warn)
    assertEquals("\"warn\"".parseJson[Level], Level.Warn)
    val unknown = intercept[ParsingException]("\"Error\"".parseJson[Level])
    assertEquals(unknown.errors.map(_.msg), Seq("expected one of \"Info\", \"Warn\", got \"Error\""))

    val message: Message = Message.Text("hi")
    assertEquals(message.toJson(), """{"@type":"Text","body":"hi"}""")
    assertEquals("""{"@type":"Txt","body":"hi"}""".parseJson[Message], message)
    assertEquals("""{"@type":"Nothing"}""".parseJson[Message], Message.Empty)
  }

  test("reject ambiguous or malformed case @aliases at derivation time") {
    val clash = compileErrors("""
      sealed trait Outer derives JsonRW
      @aliases("a") case class A(x: Int) extends Outer
      @aliases("a") case class B(x: Int) extends Outer
    """)
    assert(clash.contains("Duplicate subtype label 'a'"), clash)

    val nameClash = compileErrors("""
      sealed trait Outer derives JsonRW
      case class A(x: Int) extends Outer
      @aliases("A") case class B(x: Int) extends Outer
    """)
    assert(nameClash.contains("Duplicate subtype label 'A'"), nameClash)

    val enumClash = compileErrors("""
      enum Mode derives JsonRW:
        case Fast
        @aliases("Fast") case Slow
    """)
    assert(enumClash.contains("Duplicate enum case name 'Fast'"), enumClash)

    val repeated = compileErrors("""
      sealed trait Outer derives JsonRW
      @aliases("b", "A") case class A(x: Int) extends Outer
    """)
    assert(repeated.contains("repeats the name 'A'"), repeated)

    val empty = compileErrors("""
      sealed trait Outer derives JsonRW
      @aliases() case class A(x: Int) extends Outer
    """)
    assert(empty.contains("needs at least one alias"), empty)

    val notLiteral = compileErrors("""
      val old = "a"
      sealed trait Outer derives JsonRW
      @aliases(old) case class A(x: Int) extends Outer
    """)
    assert(notLiteral.contains("@aliases requires string literals"), notLiteral)

    val nested = compileErrors("""
      sealed trait Outer derives JsonRW
      @aliases("group") sealed trait Group extends Outer
      case class A(x: Int) extends Group
    """)
    assert(nested.contains("@aliases has no effect on nested sealed type"), nested)
  }

  test("parse unknown tags with the @fallback case, keeping the tag") {
    val unknown = """{"z":1,"@type":"Renamed","name":"x"}""".parseJson[Hook]
    assertEquals(unknown, UnknownHook("Renamed", Map("z" -> Json.Num("1"), "name" -> Json.Str("x"))))
    // The tag field is written first, also when sorting.
    assertEquals((unknown: Hook).toJson(), """{"@type":"Renamed","z":1,"name":"x"}""")
    assertEquals((unknown: Hook).toJson(sort = true), """{"@type":"Renamed","name":"x","z":1}""")
    // Known tags, and the fallback's own name, parse as usual.
    assertEquals("""{"@type":"Pushed","ref":"main"}""".parseJson[Hook], Pushed("main"))
    assertEquals("""{"@type":"UnknownHook"}""".parseJson[Hook], UnknownHook("UnknownHook", Map.empty))
    // A missing or invalid tag is still an error.
    val missing = intercept[ParsingException]("""{"ref":"main"}""".parseJson[Hook])
    assertEquals(missing.errors, Seq(ParseError("$.@type", "missing")))
    val invalid = intercept[ParsingException]("""{"@type":1}""".parseJson[Hook])
    assertEquals(invalid.errors, Seq(ParseError("$.@type", "expected String, got 1", Some("1"))))
  }

  test("a @fallback case without a tag field writes its own name") {
    assert("""{"@type":"Triangle","a":1}""".parseJson[Sign] eq OtherSign)
    assertEquals((OtherSign: Sign).toJson(), """{"@type":"OtherSign"}""")
    // A nested sealed type's fallback is also the outer type's.
    assertEquals("""{"kind":"Mole","legs":4}""".parseJson[Creature], Unseen("", Map("legs" -> Json.Num("4"))))
    assertEquals("""{"kind":"Owl","wings":2}""".parseJson[Creature], Owl(2))
    // Errors inside the fallback case are reported as usual.
    val error = intercept[ParsingException]("""{"kind":"Mole","note":1}""".parseJson[Creature])
    assertEquals(error.errors, Seq(ParseError("$.note", "expected String, got 1", Some("1"))))
  }

  test("parse unknown simple enum names with the @fallback case") {
    assertEquals("\"Purple\"".parseJson[Tint], Tint.Unknown)
    assertEquals("\"Red\"".parseJson[Tint], Tint.Red)
    assertEquals(Tint.Unknown.toJson(), "\"Unknown\"")
    val notString = intercept[ParsingException]("1".parseJson[Tint])
    assertEquals(notString.errors.map(_.msg), Seq("expected String, got 1"))
  }

  test("reject misplaced @fallback at derivation time") {
    val two = compileErrors("""
      sealed trait Outer derives JsonRW
      @fallback case class A(x: Int) extends Outer
      sealed trait Group extends Outer
      @fallback case object B extends Group
    """)
    assert(two.contains("Only one @fallback case is allowed"), two)

    val twoInEnum = compileErrors("""
      enum Mode derives JsonRW:
        @fallback case Fast
        @fallback case Slow
    """)
    assert(twoInEnum.contains("Only one @fallback case is allowed"), twoInEnum)

    val nested = compileErrors("""
      sealed trait Outer derives JsonRW
      @fallback sealed trait Group extends Outer
      case class A(x: Int) extends Group
    """)
    assert(nested.contains("@fallback goes on a case, not on nested sealed type"), nested)

    val tagType = compileErrors("""
      sealed trait Outer derives JsonRW
      @fallback case class Other(`@type`: Int) extends Outer
    """)
    assert(tagType.contains("Discriminator field '@type' of @fallback case"), tagType)
  }

  test("reject ambiguous nested sealed types at derivation time") {
    val duplicate = compileErrors("""
      sealed trait Outer derives JsonRW
      case class Leaf(x: Int) extends Outer
      sealed trait Group extends Outer
      object Group { case class Leaf(y: Int) extends Group }
    """)
    assert(duplicate.contains("Duplicate subtype label 'Leaf'"), duplicate)

    val conflict = compileErrors("""
      sealed trait Outer derives JsonRW
      @discriminator("type") sealed trait Group extends Outer
      case class Leaf(x: Int) extends Group
    """)
    assert(conflict.contains("Discriminator 'type' of nested sealed type"), conflict)

    // A case reached through two nested sealed types: one of them with another discriminator is still a conflict.
    val diamond = compileErrors("""
      sealed trait Vehicle derives JsonRW
      @discriminator("kind") sealed trait Electric extends Vehicle
      sealed trait Car extends Vehicle
      case class Tesla(range: Int) extends Electric, Car
    """)
    assert(diamond.contains("Discriminator 'kind' of nested sealed type"), diamond)
  }

}

object SumSuite {
  sealed trait Hook derives JsonRW
  case class Pushed(ref: String) extends Hook
  @fallback case class UnknownHook(`@type`: String, @other rest: Map[String, Json]) extends Hook

  sealed trait Sign derives JsonRW
  case class Square3(side: Int) extends Sign
  @fallback case object OtherSign extends Sign

  @discriminator("kind") sealed trait Creature derives JsonRW
  case class Owl(wings: Int) extends Creature
  sealed trait Hidden extends Creature
  @fallback case class Unseen(note: String = "", @other rest: Map[String, Json]) extends Hidden

  enum Tint derives JsonRW {
    case Red, Green
    @fallback case Unknown
  }

  sealed trait Figure derives JsonRW
  @aliases("circle", "round") case class Circle2(r: Int) extends Figure
  @aliases("dot") case object Dot2 extends Figure
  @aliases("Square2") case class `square-2`(side: Int) extends Figure

  @discriminator("kind") sealed trait Pet derives JsonRW
  sealed trait Feline extends Pet
  @aliases("kitty") case class Cat(name: String) extends Feline

  enum Level derives JsonRW {
    case Info
    @aliases("warn", "warning") case Warn
  }

  enum Message derives JsonRW {
    @aliases("Txt") case Text(body: String)
    @aliases("Nothing") case Empty
  }

  sealed trait Vehicle derives JsonRW
  sealed trait Electric extends Vehicle
  sealed trait Car extends Vehicle
  case class Tesla(range: Int) extends Electric, Car
  case class Bike(gears: Int) extends Vehicle

  sealed trait Shape derives JsonRW
  sealed trait Round extends Shape
  case class Circle(r: Int) extends Round
  sealed trait Polygon extends Shape derives JsonRW
  case class Square(side: Int) extends Polygon
  case class Triangle(a: Int, b: Int, c: Int) extends Polygon
  case object Dot extends Shape

  @discriminator("kind") sealed trait Animal derives JsonRW
  sealed abstract class Mammal extends Animal
  case class Dog(name: String) extends Mammal
  sealed trait Event derives JsonRW
  case class Created(name: String, `!id`: Int) extends Event
  case class Deleted(id: Int) extends Event
  case object Stopped extends Event
  case class Envelope(event: Event) derives JsonRW

  @discriminator(name = "kind")
  sealed trait Command derives JsonRW
  case class Start(job: String) extends Command
  case class Stop(job: String) extends Command

  sealed trait Tree derives JsonRW
  case class Branch(children: List[Tree]) extends Tree
  case class Leaf(value: Int) extends Tree

  sealed trait Result[+A] derives JsonRW
  case class Success[A](value: A) extends Result[A]
  case class Failure(message: String) extends Result[Nothing]

  enum Status derives JsonRW {
    case Ready, Failed
  }

  enum Color(val rgb: Int) derives JsonRW {
    case Green extends Color(0x00ff00)
    case Red extends Color(0xff0000)
  }

  case class Response(status: Status) derives JsonRW

  enum JobState derives JsonRW {
    case Idle
    case Running(job: String, attempt: Int = 1)
  }

  @discriminator("kind")
  enum Keyed derives JsonRW {
    case Entry(id: Int)
  }
}

private object SumFixtures {
  object seal {
    sealed trait SealedBase derives JsonRW
    case class SealedCase1(str: String, integer: Int) extends SealedBase
    case object SealedCase2 extends SealedBase
  }

  object annotated {

    @discriminator("tip")
    enum Annot1 derives JsonRW:
      case A
      case B(x: String)
  }

  object enums {

    enum Semaphore derives JsonRW:
      case Red, Yellow, Green

    enum Color(val rgb: Int) derives JsonRW:
      case Red extends Color(0xff0000)
      case Green extends Color(0x00ff00)
      case Blue extends Color(0x0000ff)

    enum Enum1 derives JsonRW:
      case Enum1Case(str: String, integer: Option[Int])
      case Enum2Case()
      case `eNum CaseD`

    object inner {
      object buried {
        enum Inside derives JsonRW:
          case Abc
      }
    }
  }

  sealed trait Expr[T] derives JsonRW
  case class Const[T](value: T) extends Expr[T]
  case class Add[T](left: Expr[T], right: Expr[T]) extends Expr[T]
}
