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

When writing, `None` fields are written as `null`.  
If you need to omit a key, or tell "missing" and "null" apart, use [`Patch`](/howtos/patch-requests.html).
