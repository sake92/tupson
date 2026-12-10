# tupson

Stupid simple, minimalistic Scala 3 library for writing and reading JSON.

## Highlights

- **Simple**: add `derives JsonRW`, then call `.toJson` and `.parseJson[T]`. No codecs to wire up by hand.
- **Cross-platform**: one API on the JVM, Scala.js and Scala Native.
- **Built for Scala 3**: case classes, sealed traits, enums, union types, named tuples and literal types.
- **Fast**: built on [jsoniter-scala](https://github.com/plokhotnyuk/jsoniter-scala)'s core reader/writer. On the JVM a nested object decodes in ~0.4 µs, and 10,000 records encode in ~2 ms ([benchmarks](benchmarks/tupson/README.md)).
- **Helpful errors**: parsing reports every problem at once, with a JSON path for each (`$.address.street`).
- **Sensible defaults**: missing keys fall back to constructor defaults, `None`, empty collections.
- **Integrations**: [sconfig](https://sake92.github.io/tupson/tutorials/parsing-config.html) (HOCON, `tupson-config`, JVM/JS/Native) and [sttp client4](https://sake92.github.io/tupson/tutorials/sttp.html) (`tupson-sttp`, JVM/JS/Native).
- **Code generation**: [openapi4s](https://github.com/sake92/openapi4s) generates Scala 3 models (plus routes, clients and validators) from OpenAPI 3.0/3.1 specs and plain JSON Schemas ([how-to](https://sake92.github.io/tupson/howtos/openapi-codegen.html)).

## How it compares to other libraries

[comparison/results/behavior.md](comparison/results/behavior.md) runs the same inputs through Tupson, circe, jsoniter-scala, upickle, zio-json and play-json: defaults, error messages, silently wrong values, and what each can do with configuration. Speed is compared in [benchmarks/comparison](benchmarks/comparison/README.md).

## Install

Requires Scala 3.9 or newer (Tupson is published with Scala 3.9.0).

```scala
// Mill
mvn"ba.sake::tupson:0.33.0"
// sbt
"ba.sake" %%% "tupson" % "0.33.0"
// Scala CLI
//> using dep ba.sake::tupson:0.33.0
```

## Docs

Full documentation lives at https://sake92.github.io/tupson:
[quickstart](https://sake92.github.io/tupson/tutorials/quickstart.html),
[tutorials](https://sake92.github.io/tupson/tutorials/),
[how-tos](https://sake92.github.io/tupson/howtos/) and
[reference](https://sake92.github.io/tupson/reference/).

## Benchmarks

Benchmarks run on the JVM, Scala Native and Scala.js. See [benchmarks/tupson/README.md](benchmarks/tupson/README.md) for
reference results and how to run them.

## Cheatsheet

All examples use:

```scala
import ba.sake.tupson.{*, given}
```

**Case classes** derive `JsonRW` and map naturally to JSON objects, including nested products. See [case classes](https://sake92.github.io/tupson/reference/case-classes.html).

```scala
case class Address(street: String) derives JsonRW
case class Person(name: String, age: Int, address: Address) derives JsonRW

Person("Meho", 33, Address("Sebilj")).toJson()
// {"name":"Meho","age":33,"address":{"street":"Sebilj"}}
```

**Built-in types** work out of the box for primitives, `Option`, collections, and `Map[String, T]`. See [Option](https://sake92.github.io/tupson/reference/option.html), [collections](https://sake92.github.io/tupson/reference/collections.html), and [maps](https://sake92.github.io/tupson/reference/maps.html).

```scala
case class Payload(tags: Seq[String], port: Option[Int], flags: Map[String, Boolean]) derives JsonRW

Payload(Seq("prod", "blue"), Some(8080), Map("safe" -> true)).toJson()
// {"tags":["prod","blue"],"port":8080,"flags":{"safe":true}}
```

**Missing keys** fall back to constructor defaults, then to empty values for `Option`, collections, `Map` and `Patch`.

```scala
case class Conf(host: Option[String] = Some("localhost"), ports: Seq[Int], labels: Map[String, String]) derives JsonRW

"""{}""".parseJson[Conf]
// Conf(Some("localhost"),List(),Map())
```

**Sum types** use `@type` by default, and you can rename the discriminator with `@discriminator`. See [sum types](https://sake92.github.io/tupson/reference/sum-types.html).

```scala
sealed trait Expr derives JsonRW
case class Const(value: Int) extends Expr
case class Add(left: Expr, right: Expr) extends Expr

(Add(Const(1), Const(2)): Expr).toJson() // ascribe the sealed parent: subtypes have no codec of their own
// {"@type":"Add","left":{"@type":"Const","value":1},"right":{"@type":"Const","value":2}}
```

**Generic ADTs** work too for parameterized products and sums, so reusable wrappers and expression trees can still derive automatically. See [quickstart](https://sake92.github.io/tupson/tutorials/quickstart.html).

```scala
case class Gen[T](value: T) derives JsonRW

sealed trait ExprT[T] derives JsonRW
case class ConstT[T](value: T) extends ExprT[T]
case class AddT[T](left: ExprT[T], right: ExprT[T]) extends ExprT[T]

val expr: ExprT[Gen[Int]] = AddT(ConstT(Gen(1)), ConstT(Gen(2)))
expr.toJson()
// {"@type":"AddT","left":{"@type":"ConstT","value":{"value":1}},"right":{"@type":"ConstT","value":{"value":2}}}
```

**Simple enums** with only singleton cases are encoded as JSON strings. See [simple enums](https://sake92.github.io/tupson/reference/simple-enums.html).

```scala
enum Semaphore derives JsonRW:
  case Red, Yellow, Green

Semaphore.Red.toJson()
// "Red"
```

**Union types** parse left-to-right and write using the runtime type of the value. See [union types](https://sake92.github.io/tupson/reference/union-types.html).

```scala
"""{"name":"Mujo","age":35}""".parseJson[(name: String, age: Int) | String]
// (name = "Mujo", age = 35)

val value: Int | String = "abc"
value.toJson()
// "abc"
```

**Named tuples** are written as JSON objects, including literal members. See [named tuples](https://sake92.github.io/tupson/reference/named-tuples.html).

```scala
type PersonRow = (name: String, age: Int)

val row: PersonRow = (name = "Mujo", age = 35)
row.toJson()
// {"name":"Mujo","age":35}
```

**Literal types** are supported in case classes, named tuples, and unions, and parsing enforces the exact literal value.

```scala
case class Marker(kind: "abc") derives JsonRW

Marker("abc").toJson()
// {"kind":"abc"}

"""{"kind":"abc"}""".parseJson[Marker]
// Marker("abc")
```

**Output format** is compact with keys in declaration order by default. Pass `spaces` to pretty-print and `sort = true` to sort keys. See [writing](https://sake92.github.io/tupson/tutorials/writing.html).

```scala
Person("Meho", 33, Address("Sebilj")).toJson(spaces = 2, sort = true)
```

**Plain classes and validated wrappers** get a codec by mapping an existing one with `bimap` / `emap`. See [plain classes](https://sake92.github.io/tupson/howtos/plain-classes.html).

```scala
class Money(val amount: Long, val currency: String)
object Money:
  given JsonRW[Money] = JsonRW[(amount: Long, currency: String)]
    .bimap(t => Money(t.amount, t.currency))(m => (amount = m.amount, currency = m.currency))

case class Email(value: String)
object Email:
  given JsonRW[Email] = JsonRW[String].emap(s => Either.cond(s.contains('@'), Email(s), "must contain @"))(_.value)
```

**Dynamic JSON** is available through the `Json` type when a field needs to stay untyped, and `@other` keeps unknown keys. See [dynamic JSON](https://sake92.github.io/tupson/reference/dynamic-json.html).

```scala
case class Event(kind: String, data: Json) derives JsonRW
case class Doc(id: String, @other extra: Map[String, Json]) derives JsonRW
```

**@flatten** inlines a nested case class's fields into the parent object. See [flatten and other](https://sake92.github.io/tupson/reference/object-annotations.html).

```scala
case class Audit(createdBy: String) derives JsonRW
case class Document(id: String, @flatten audit: Audit) derives JsonRW
// {"id":"doc-1","createdBy":"ada"}
```

**PATCH requests** use the built-in `Patch[T]`: a missing key is `Patch.Keep` and is omitted when writing. See [PATCH requests](https://sake92.github.io/tupson/howtos/patch-requests.html).

```scala
case class UserPatch(name: Patch[String], address: Patch[Option[String]]) derives JsonRW
```

**Streaming** reads and writes large JSON arrays and NDJSON one value at a time. See [streaming](https://sake92.github.io/tupson/tutorials/streaming.html).

```scala
records.writeJsonLines(outputStream)
val stream = inputStream.parseJsonLines[Record] // Iterator[Record] & AutoCloseable
```
