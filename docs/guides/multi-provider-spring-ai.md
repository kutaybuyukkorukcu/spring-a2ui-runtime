# Multi-provider Spring AI

OpenAI remains the **golden path** for getting started. spring-a2ui uses Spring
AI `ChatClient` + tools. Explicit chat providers on **v4.0.0** are OpenAI,
Anthropic, and Google GenAI. The host brings the chat model. This runtime does
not add a provider dependency.

Getting started stays OpenAI-default: [Getting started](getting-started.md).
The compose decision is [ADR 006](../adr/006-prompt-first-generation.md).

## What the runtime already does

Provider-aware chat option customizers exist for OpenAI and Anthropic
(classpath-conditional in `a2ui-runtime-spring-starter`). Google GenAI uses the
generic customizer. Deterministic model and token limits are applied via
advisors when enabled; Anthropic no longer copies temperature / top-p / top-k
on Spring AI 2.1. Policy apply preserves tool callbacks on provider options
when the upstream stack attaches them.

Dynamic compose is **prompt-first**. The primary prompt asks for `generateA2Ui`.
The planner prompt asks for `renderA2Ui` exactly once. Both tools stay one-shot
(`returnDirect`). The runtime does not set `tool_choice`. Catalog validation
retries the planner once. The active provider comes from the configured chat
model property (`A2UiProviderResolver`): OpenAI, then Anthropic, then Google
GenAI. When no model property is set, a single recognized `ChatOptions` type on
the classpath is used. Several types and no configured provider is ambiguous.

Checked against Spring AI **`2.1.0`** and Spring Boot **`4.2.0`** (BOM in the root `pom.xml`, reactor **`4.0.0-SNAPSHOT`**). Java **21**.

## Explicit providers

| Provider | Dynamic compose | What the host brings |
|----------|-----------------|----------------------|
| OpenAI | Prompt-first tools, catalog validation, one retry | `spring-ai-openai` (optional starter dependency) |
| OpenAI-compatible base URL (the OpenAI client) | Same OpenAI path | OpenAI starter plus that server's base URL |
| Anthropic | Same prompt-first path | `spring-ai-anthropic` (optional starter dependency) |
| Google GenAI | Same prompt-first path | Host-supplied `spring-ai-google-genai`. This runtime does not depend on it. |

Mistral, Bedrock, and Ollama are not explicit support on this line. Vertex
Gemini chat and native Azure OpenAI chat are not published as chat modules on
Spring AI 2.1.

Set the chat model property for the provider you run
(`spring.ai.openai.chat.options.model`,
`spring.ai.anthropic.chat.options.model`,
`spring.ai.google.genai.chat.options.model`). The first configured property in
that resolver order wins. OpenAI is first, so a leftover OpenAI model property
selects the OpenAI path.

## Live smoke

Mocked HTTP tests assert the OpenAI and Anthropic request bodies that Spring AI
sends. They do not call a provider. A mocked Anthropic dynamic stream emits a
validated surface. Those requests register one tool per hop and do not set a
named `tool_choice`.

Live dynamic compose through this runtime was not run for this change.

## Recipes

### OpenAI (default)

The showcase defaults to **`gpt-6-luna`** with **`reasoning-effort: none`**
(overridable via OPENAI_MODEL and OPENAI_REASONING_EFFORT). Dynamic compose
uses Spring AI’s OpenAI client on **Chat Completions** with tool calling;
`gpt-6-luna` requires reasoning effort `none` on that API. GPT-6 models with
non-`none` reasoning need OpenAI’s **Responses** API — not wired in this runtime
yet (Spring AI exposes `spring.ai.openai.responses.*` separately).

Until OpenAI retires **`gpt-4.1`** (scheduled **2027-01-14**), hosts can still
point the showcase at it with `OPENAI_MODEL=gpt-4.1` (no reasoning-effort
override needed for classic Chat Completions models).

```yaml
spring:
  ai:
    openai:
      api-key: ${OPENAI_API_KEY}
      chat:
        options:
          model: gpt-6-luna
          reasoning-effort: none
          temperature: 0.0
```

Dependency: `spring-ai-openai-spring-boot-starter`.

### Groq (OpenAI-compatible base URL)

Showcase already accepts `GROQ_API_KEY` / `OPENAI_BASE_URL` overrides:

```bash
export GROQ_API_KEY=...
export OPENAI_BASE_URL=https://api.groq.com/openai
export OPENAI_MODEL=llama-3.3-70b-versatile
mvn -pl apps/be-transform-showcase spring-boot:run \
  -Dspring-boot.run.arguments="--spring.profiles.active=template"
```

The template profile is optional frozen-capability smoke; the showcase default is dynamic.

```yaml
spring:
  ai:
    openai:
      api-key: ${GROQ_API_KEY}
      base-url: https://api.groq.com/openai
      chat:
        options:
          model: llama-3.3-70b-versatile
          temperature: 0.0
```

Still uses the OpenAI Spring AI starter against Groq’s compatible API.

### Anthropic

```xml
<dependency>
  <groupId>org.springframework.ai</groupId>
  <artifactId>spring-ai-anthropic-spring-boot-starter</artifactId>
</dependency>
```

```yaml
spring:
  ai:
    anthropic:
      api-key: ${ANTHROPIC_API_KEY}
      chat:
        options:
          model: claude-sonnet-4-20250514
          temperature: 0.0
```

Dynamic compose asks for `generateA2Ui` and `renderA2Ui` in the prompt. It does
not set `tool_choice`. Template mode and host `assemble` do not use those tools.

### Google GenAI

The host adds `spring-ai-google-genai`. This runtime does not depend on it.

```yaml
spring:
  ai:
    google:
      genai:
        api-key: ${GOOGLE_API_KEY}
        chat:
          options:
            model: gemini-2.0-flash
            temperature: 0.0
```

Set `spring.ai.google.genai.chat.options.model` so `A2UiProviderResolver` selects
Google GenAI. Dynamic compose uses the same prompt-first path as OpenAI and
Anthropic.

## Smoke checklist (alternate provider)

Use this before calling a non-OpenAI stack “production ready”:

1. [ ] Boot starts with the alternate starter / base-url on the classpath  
2. [ ] `POST /a2ui/surface/stream` with a **template** prompt returns `createSurface` / `updateComponents` / `done`  
3. [ ] With `lifecycle-events: true`, utilization events appear if expected  
4. [ ] `POST /a2ui/actions` with a known action (`approve` / `confirm`) returns ack messages  
5. [ ] Dynamic profile: one successful surface. The model must call the prompted tool; catalog validation retries once  
6. [ ] Actuator: `a2ui.template.rendered` or `a2ui.dynamic.surface.generated` increments ([ops](ops-and-diagnostics.md))

Showcase write-gate path: [Action round-trip](action-round-trip.md).

## Honest limits

| Topic | Reality |
|-------|---------|
| Explicit providers | OpenAI, Anthropic, and Google GenAI. An OpenAI-compatible base URL stays on the OpenAI client. |
| Dynamic compose | Prompt-first tools, catalog validation, one planner retry. No `tool_choice`. |
| Schema / JSON mode | `NONE` or `JSON_OBJECT` only. Dynamic mode resolves to `NONE`. There is no `JSON_SCHEMA` mode. |
| Cost / latency | Varies widely — budget in [ops](ops-and-diagnostics.md) |

## Next reading

* [Getting started](getting-started.md)  
* [Ops and diagnostics](ops-and-diagnostics.md)  
* [Golden-path cookbook](golden-path-cookbook.md)  
* [Dynamic generative UI](dynamic-generative-ui.md)  
