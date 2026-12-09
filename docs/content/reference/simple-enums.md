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

To rename a case without breaking existing JSON, annotate it with `@named`.
Its `aliases` are also accepted when parsing:

```scala
enum Level derives JsonRW:
  case Info
  @named("warn", aliases = Seq("Warn", "warning")) case Warn

Level.Warn.toJson()
// "warn"

""" "Warn" """.parseJson[Level]
// Warn
```

See [renaming cases](/reference/sum-types.html#renaming-cases) for the rules.
