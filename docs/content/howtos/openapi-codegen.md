---
layout: howto.html
title: Generate models from OpenAPI / JSON Schema
description: Generating Tupson models from OpenAPI specs and JSON Schemas with openapi4s
---

# {{ page.title }}

If you already have an OpenAPI spec or a JSON Schema, you don't need to write the case classes by hand.  
[openapi4s](https://github.com/sake92/openapi4s) generates idiomatic Scala 3 code from:
- OpenAPI 3.0 and 3.1 specs: models, HTTP server routes, clients and validators
- plain JSON Schemas: models

It can be used via:
- the [CLI](https://sake92.github.io/openapi4s/reference/cli.html)
- the [sbt plugin](https://github.com/sake92/sbt-openapi4s)
- the [Mill plugin](https://github.com/sake92/mill-openapi4s)
- the [Deder plugin](https://github.com/sake92/deder-plugins/tree/main/deder-openapi4s)

See the [openapi4s docs](https://sake92.github.io/openapi4s/) for setup and configuration.
