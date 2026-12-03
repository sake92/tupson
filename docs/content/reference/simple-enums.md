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
// ParsingException: Key '$' with value '"Blue"' should be one of 'Red', 'Yellow', 'Green'
```

If any case has parameters, the whole enum is a [sum type](/reference/sum-types.html) and uses a discriminator object instead.
