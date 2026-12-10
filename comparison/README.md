# Comparison

Compares Tupson with the most popular maintained Scala 3 JSON libraries: circe, jsoniter-scala, upickle, zio-json
and play-json. They are dependencies of this module only, never of Tupson.

Run it with:

```sh
deder exec -m comparison -t runMain comparison.behavior
```

It writes [results/behavior.md](results/behavior.md): a summary, each library's defaults, and every case.

- `src/comparison/Models.scala`: plain case classes, enums and sealed traits, with no codecs.
- `src/comparison/libs`: one adapter per library. Each derives its codecs the way the library's docs show, with
  default settings, so the tables show what users get out of the box.
- `src/comparison/Cases.scala`: the cases. Enum and type tag cases write a value with each library first, then
  change that JSON, so every library is tested against its own format. A case marks a result as a silently wrong
  value only when there is no reasonable debate (an overflowed `Int`, a `null` in a `List[Int]`); lenient choices
  like reading `"1"` as an `Int` are listed, not judged.
- `src/comparison/Configured.scala` and `src/comparison/libs/*Configured.scala`: everyday needs that take a
  setting (renaming, aliases, flattening, ...). Each library uses its own annotated models, and every setting is run
  and checked, so a cell never claims more than the library does.

To add a library, implement `Lib` and add it to `allLibs` in `Main.scala`.

Speed is measured separately, through the same adapters: see [`benchmarks/comparison`](../benchmarks/comparison/README.md).
