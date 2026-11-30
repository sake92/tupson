---
title: How Tos
description: Tupson How Tos
pagination:
  enabled: false
---

# {{ page.title }}


Here are some common questions and answers you might have when using Tupson.

{%

set howtos = [
    { label: "Codecs for Plain Classes", url: "/howtos/plain-classes.html" },
    { label: "Weird Key Names", url: "/howtos/weird-key-names.html" },
    { label: "Backwards Compatibility", url: "/howtos/back-compat.html" },
    { label: "PATCH Requests", url: "/howtos/patch-requests.html" },
    { label: "Generate Models from OpenAPI / JSON Schema", url: "/howtos/openapi-codegen.html" }
]

%}

{% for howto in howtos %}- [{{ howto.label }}]({{ howto.url}})
{% endfor %}
