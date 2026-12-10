---
layout: tutorial.html
title: Config (HOCON)
description: sconfig (HOCON) integration
---

# {{ page.title }}


Tupson integrates with [sconfig](https://github.com/ekrich/sconfig), a Scala port of the [Typesafe config library](https://github.com/lightbend/config) that runs on the JVM, Scala.js and Scala Native.  

You will need to add this dependency:
```scala
// Mill
mvn"ba.sake::tupson-config::{{site.data.project.artifact.version}}"
// sbt
"ba.sake" %%% "tupson-config" % "{{site.data.project.artifact.version}}"
// Scala CLI
//> using dep ba.sake::tupson-config:{{site.data.project.artifact.version}}
```

> Real-world example in [sharaf-petclinic](https://github.com/sake92/sharaf-petclinic/blob/main/app/src/ba/sake/sharaf/petclinic/PetclinicConfig.scala)

## Usage

You can call `.parseConfig[MyConf]` function on a `Config` to parse it to the desired type:

```scala
import java.net.URL
import org.ekrich.config.ConfigFactory
import ba.sake.tupson.{given, *}
import ba.sake.tupson.config.*

case class MyConf(
  port: Int,
  url: URL,
  string: String,
  seq: Seq[String]
) derives JsonRW

val rawConfig = ConfigFactory.parseString("""
  port = 7777
  url = "http://example.com"
  string = "str"
  seq = [a, "b", c]
""")

val myConf = rawConfig.parseConfig[MyConf]
// MyConf(7777,http://example.com,str,List(a, b, c))
```

## Platforms

Parsing a `Config` works the same everywhere.
Loading one differs: on the JVM, `ConfigFactory.load()` reads `application.conf` from the classpath and applies system property and environment variable overrides, as Typesafe config does.
Scala.js and Scala Native have no classpath resources, so build the `Config` with `ConfigFactory.parseString` (or `parseFile` on Native) instead.

## Migrating from Typesafe config

Before 0.35.0, `tupson-config` was built on `com.typesafe:config`.
sconfig keeps the same API in another package, so change the imports from `com.typesafe.config.*` to `org.ekrich.config.*`.
A few Java getters are plain Scala methods in sconfig, e.g. `config.root` instead of `config.root()`; see the [sconfig docs](https://github.com/ekrich/sconfig) for details.

