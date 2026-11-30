---
layout: howto.html
title: Using weird key names
description: Using weird key names in Tupson
---

# {{ page.title }}

Sometimes you need spaces or other characters in your JSON keys.  
You can use Scala's "backticks" language feature for that:

```scala
case class Address(`street no`: String) derives JsonRW

val address = Address("My Street 123")

println(address.toJson())
// {"street no":"My Street 123"}
```

Tupson has no field renaming annotations or naming strategies (see [philosophy](/philosophy)).  
If your JSON uses `snake_case`, either name the fields that way, or keep a separate JSON model and map it to your domain model.
