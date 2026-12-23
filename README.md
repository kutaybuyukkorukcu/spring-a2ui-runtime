# spring-a2ui-runtime

[![CI](https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/actions/workflows/ci.yml/badge.svg)](https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](LICENSE)
[![Maven Central](https://img.shields.io/maven-central/v/com.kutaybuyukkorukcu.a2ui.runtime/a2ui-runtime-spring-web-starter.svg?label=Maven%20Central)](https://central.sonatype.com/artifact/com.kutaybuyukkorukcu.a2ui.runtime/a2ui-runtime-spring-web-starter)

Canonical GitHub repository: [`kutaybuyukkorukcu/spring-a2ui-runtime`](https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime).

A Spring Boot runtime for reliable, deterministic UI from model output. [A2UI](https://a2ui.org/) is the envelope format. The catalog is the contract. You register the component types and props. The runtime validates every envelope against that catalog before it streams the surface.

You keep the design system and the frontend. The runtime owns compose, validate, stream, fail-fast, and actions. A surface is a process step or a page slot in a product you already ship. Identity: [ADR 002](docs/adr/002-in-product-surfaces.md).

## Try it in 5 minutes

No API key required — the showcase **keyless** profile returns one fixed, catalog-validated A2UI v1.0 surface.

```shell
git clone https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime.git
cd spring-a2ui-runtime
mvn -pl apps/be-transform-showcase -am -DskipTests -B -ntp package && \
java -jar apps/be-transform-showcase/target/a2ui-showcase-host-*.jar \
  --spring.profiles.active=keyless
```

In another terminal, stream a surface (port **5001**):

```shell
curl -N -X POST http://localhost:5001/a2ui/surface/stream \
  -H 'Content-Type: application/json' \
  -H 'Accept: text/event-stream' \
  -d '{"content":"Show the keyless surface","metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"]}}}}'
```

You should see SSE events `createSurface`, `updateComponents`, text **Keyless showcase**, then `done` (v1.0 envelopes; no `event:error`). Optional UI: [`apps/fe-a2ui-demo`](apps/fe-a2ui-demo) on port 3000 pointed at `http://localhost:5001`.

To call a real model, drop the profile flag and set `OPENAI_API_KEY` (or your Spring AI provider). Details: [Getting started](docs/guides/getting-started.md).

Wire the starter into **your** app with your own catalog: [Mixed flow in your Spring Boot app](docs/guides/mixed-flow-in-your-app.md).

## Status

Library **`3.1.0`** is the current A2UI **v1.0** line (`3.1.0-SNAPSHOT` on `main` until the owner tags Central). **`3.0.0`** remains the last published Central release until then. The line breaks **`2.2.x`** (A2UI v0.9.1). **`1.1.x`** stays the v0.8 Legacy patch line. See [Migrating to v1.0](docs/guides/migrating-to-v1.0.md).

Both generation modes ship. **When to use them** is [ADR 002](docs/adr/002-in-product-surfaces.md):

| Mode | Property | When to use it |
| ---- | -------- | -------------- |
| Dynamic | `a2ui.web.runtime.generation-mode=dynamic` | **Unknown structure** — this case’s tree from the **active** catalog (vendored basic + host-registered catalogs). Engineering gravity. |
| Template | `a2ui.web.runtime.generation-mode=template` | Frozen capability: LLM selects a registered spec and fills slots. Prefer host `assemble` when the tree is already known (no model call). |

Surfaces are streamed as **A2UI v1.0 envelopes over SSE** (`"version":"1.0"`, `createSurface` / `updateComponents` / `updateDataModel`). See [Migrating to v1.0](docs/guides/migrating-to-v1.0.md). Catalog schemas + FE renderers stay with you; we validate/generate ([catalog ownership](docs/platform.md#catalog-ownership-a2ui-aligned)).

## Getting started

Add the web starter to a Spring Boot 4.2+ application (Java 21) that already configures Spring AI chat:

```xml
<dependency>
  <groupId>com.kutaybuyukkorukcu.a2ui.runtime</groupId>
  <artifactId>a2ui-runtime-spring-web-starter</artifactId>
  <version>3.1.0</version>
</dependency>
```

`3.1.0` speaks A2UI v1.0. Stay on `2.2.0` when the client still speaks A2UI v0.9.1.

Set a generation mode explicitly (library default is `dynamic` if omitted). Use **dynamic** when this case’s tree is not predetermined; use **template** only if you still want LLM slot-fill of a registered spec. Known acks should **assemble** in the host with no model call.

```yaml
a2ui:
  web:
    runtime:
      generation-mode: dynamic   # or: template (frozen capability)
```

Then stream a surface:

```http
POST /a2ui/surface/stream
Content-Type: application/json
Accept: text/event-stream

{
  "content": "Show a simple login form",
  "metadata": {
    "a2uiRendererCapabilities": {
      "1.0": {
        "supportedCatalogIds": [
          "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
        ]
      }
    }
  }
}
```

Step-by-step setup, client notes, and common errors:
[Getting started](docs/guides/getting-started.md).

API details: [REST API](docs/rest-api.md).

Dynamic mode internals: [Dynamic generative UI](docs/guides/dynamic-generative-ui.md).

## Modules

| Artifact | Purpose |
| -------- | ------- |
| `a2ui-runtime-core` | A2UI models, catalogs, validation |
| `a2ui-runtime-spring-starter` | Spring AI orchestration for template and dynamic generation |
| `a2ui-runtime-spring-web-starter` | Auto-configured HTTP endpoints (`/a2ui/**`) |
| `a2ui-agent-starter` | Optional companion: host-tool facts hop before compose ([guide](docs/guides/agent-starter.md)) |

Sample apps under `apps/` (`be-transform-showcase`, `fe-a2ui-demo`) are for local demos and are **not** published to Maven Central.

## What the runtime does

* Streams A2UI v1.0 envelopes (`createSurface`, `updateComponents`, `updateDataModel`, `deleteSurface`, `callRendererFunction`, `agentFunctionResponse`) over SSE
* Sets `catalogId` on `createSurface` from the catalog the client and the server negotiate
* Validates messages against the **active** catalog (vendored basic v1.0, plus host-registered catalogs via [`A2UiCatalogContribution`](docs/guides/registering-catalogs.md))
* Fails fast with SSE `event: error` — no silent fallback surfaces
* Offers template tools for deterministic UX and a two-hop dynamic path for catalog composition
* Explicit chat providers on this line: OpenAI, Anthropic, and Google GenAI. Dynamic compose is prompt-first (no `tool_choice`); see [ADR 006](docs/adr/006-prompt-first-generation.md)
* Retries dynamic assembly once with validation diagnostics, then errors
* Exposes Micrometer counters for dynamic generation / validation
* Does **not** ship your design-system components — you author A2UI catalogs + FE renderers; we enforce on the JVM

## Running the samples

```shell
export OPENAI_API_KEY=...
# Showcase OpenAI defaults: gpt-6-luna, reasoning-effort none (OPENAI_MODEL / OPENAI_REASONING_EFFORT)

# Backend — dynamic slot demo (showcase default)
mvn -pl apps/be-transform-showcase spring-boot:run

# Backend — template profile (frozen-capability smoke)
mvn -pl apps/be-transform-showcase spring-boot:run \
  -Dspring-boot.run.arguments="--spring.profiles.active=template"

# Backend — keyless profile (fixed tool-call surface, no provider key)
mvn -pl apps/be-transform-showcase spring-boot:run \
  -Dspring-boot.run.arguments="--spring.profiles.active=keyless"

# Frontend
cd apps/fe-a2ui-demo && npm install && npm run dev
```

The showcase listens on port `5001` by default.

`apps/fe-a2ui-demo` uses `@a2ui/react` and `@a2ui/web_core` **0.16.1**. It negotiates the v1.0 basic catalog and posts the renderer's `{"version":"1.0",...}` envelopes to `POST /a2ui/actions`. See [Migrating to v1.0](docs/guides/migrating-to-v1.0.md).

## Building from source

```shell
mvn verify -B -ntp
```

See [CONTRIBUTING.md](CONTRIBUTING.md) for layout, PR expectations, and formatting.

## Documentation

* [Runtime positioning](docs/platform.md) — what we are, catalog ownership, roadmap  
* [Getting started](docs/guides/getting-started.md)  
* [Mixed flow in your Spring Boot app](docs/guides/mixed-flow-in-your-app.md) — catalog, assemble vs compose, checkout rule  
* [Golden-path cookbook](docs/guides/golden-path-cookbook.md) — product loop  
* [Ops and diagnostics](docs/guides/ops-and-diagnostics.md) · [Multi-provider Spring AI](docs/guides/multi-provider-spring-ai.md)  
* [Action round-trip](docs/guides/action-round-trip.md) · [Flow recompose](docs/guides/flow-recompose.md) · [FE binding](docs/guides/fe-design-system-binding.md)  
* [REST API](docs/rest-api.md)  
* [Dynamic generative UI](docs/guides/dynamic-generative-ui.md)  
* [Slots](docs/guides/slots.md)  
* [Hosting actions](docs/guides/hosting-actions.md)  
* [Changelog](CHANGELOG.md)  
* [Backlog](BACKLOG.md) — execution order (near-term priority is locked)  
* [ADR 001](docs/adr/001-streaming-surface-generation.md) · [ADR 002](docs/adr/002-in-product-surfaces.md) · [ADR 003](docs/adr/003-catalog-scoped-fail-fast.md)  

See also [CONTRIBUTING.md](CONTRIBUTING.md) for ADRs.

## Contributing

Contributions are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) and the
[Code of Conduct](CODE_OF_CONDUCT.md) before opening a pull request.

Security reports: [SECURITY.md](SECURITY.md).

## License

This project is licensed under the [MIT License](LICENSE).
