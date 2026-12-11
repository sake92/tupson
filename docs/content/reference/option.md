---
layout: reference.html
title: Option
description: Working with Option in Tupson
---

# {{ page.title }}

`None` corresponds to JSON's `null`.  

```scala
Option.empty[String].toJson()
// null

Option("str").toJson()
// "str"
```

```scala
""" null """.parseJson[Option[String]]
// None

""" "str" """.parseJson[Option[String]]
// Some(str)
```

## Option fields

In a case class, both a `null` value and a **missing** key parse as `None`, unless the field has a different default:

```scala
case class Conf(host: Option[String], port: Option[Int] = Some(8080)) derives JsonRW

"{}".parseJson[Conf]
// Conf(None,Some(8080))

"""{"port":null}""".parseJson[Conf]
// Conf(None,None)
```

When writing, `None` fields are written as `null`. Pass `dropNone = true` to leave them out instead:

```scala
Conf(None, None).toJson()
// {"host":null,"port":null}

Conf(None, None).toJson(dropNone = true)
// {"port":null}
```

A field is left out only if the missing key reads back as `None`: `port` stays, since it would read back as `Some(8080)`.
The same holds for the fields of a [`@flatten`](/reference/object-annotations.html) parameter that has a default.
`dropNone` applies to [named tuple](/reference/named-tuples.html) members too: a missing key reads back as `None`, so a `None` member is left out.  
`writeJson`, `writeJsonArray` and `writeJsonLines` take `dropNone` too.

To tell "missing" and "null" apart, use [`Patch`](/howtos/patch-requests.html).
