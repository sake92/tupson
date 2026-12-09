---
layout: reference.html
title: Simple Enums
description: Working with Simple Enums in Tupson
---

# {{ page.title }}


Simple enums are (de)serialized as JSON strings.  
By "simple" we mean an enum that only has "singleton cases" as defined in the [docs](https://docs.scala-lang.org/scala3/reference/enums/desugarEnums.html).  
That is, an enum whose `case`s don't have a parameter clause.

```scala
enum Semaphore derives JsonRW:
  case Red, Yellow, Green

Semaphore.Red.toJson()
// "Red"

""" "Green" """.parseJson[Semaphore]
// Green

""" "Blue" """.parseJson[Semaphore]
// ParsingException: $: expected one of "Red", "Yellow", "Green", got "Blue"
```

If any case has parameters, the whole enum is a [sum type](/reference/sum-types.html) and uses a discriminator object instead.

To parse names your code doesn't know yet, e.g. ones added by a newer producer, mark one case `@fallback`:

```scala
enum Tint derives JsonRW:
  case Red, Green
  @fallback case Unknown

""" "Purple" """.parseJson[Tint]
// Unknown
```

A simple enum can't keep the unknown name: `Tint.Unknown` is written as `"Unknown"`.

To rename a case without breaking existing JSON, list its old names in `@aliases`.
They are accepted when parsing; writing uses the Scala name:

```scala
enum Level derives JsonRW:
  case Info
  @aliases("Warn", "warning") case Warning

Level.Warning.toJson()
// "Warning"

""" "Warn" """.parseJson[Level]
// Warning
```

See [renaming cases](/reference/sum-types.html#renaming-cases) for the rules.
