# Mixed flow in your Spring Boot app

Wire **spring-a2ui-runtime** into an app you already ship, register **your**
catalog vocabulary, and mix **generative**, **host-assembled**, and **static**
UI in one product loop. A2UI **v1.0** is the wire format (`"version":"1.0"`).
Your components and renderers stay yours; the runtime validates every envelope
against the active catalog before it streams.

Try the runtime with no API key first: [Try it in 5 minutes](../../README.md#try-it-in-5-minutes).
Shorter first stream: [Getting started](getting-started.md).

Positioning: [Runtime](../platform.md) · in-product steps and page regions
([ADR 002](../adr/002-in-product-surfaces.md)).

## Mixed-flow rule (checkout and payment)

**Checkout and payment steps are host-assembled or fully static UI — never
generative.** High-trust, pixel-critical, or regulated flows belong in code
you own. Use dynamic compose only when this case’s field set or tree is not
predetermined.

| When | Mechanism | Model call? |
| ---- | --------- | ----------- |
| Unknown structure for this case | `POST /a2ui/surface/stream` (dynamic mode) | Yes (two-hop compose) |
| Known layout (brief, approval, outcome, checkout) | Host `A2UiSurfaceAssemblyService.assemble(...)` | No |
| Nav, chrome, marketing | Static UI in your FE | No |

`a2ui.web.runtime.generation-mode` is **one setting for the whole app**
(`dynamic` or `template`). There is no per-request compose toggle. You decide
which steps are fixed and which are generated in **`A2UiActionHandler`** (or
your controllers): call `assemble` for fixed steps, call the stream endpoint
for unknown steps. The showcase does exactly that — generative intake, then
assembled approval ([`apps/be-transform-showcase`](../../apps/be-transform-showcase/README.md)).

## 1. Add the web starter

In a Spring Boot **3.4+** app on **Java 21**, add the starter and Spring AI
chat (OpenAI is the path this repo tests most often):

```xml
<dependency>
  <groupId>com.kutaybuyukkorukcu.a2ui.runtime</groupId>
  <artifactId>a2ui-runtime-spring-web-starter</artifactId>
  <version>3.1.0</version>
</dependency>
```

```yaml
spring:
  ai:
    openai:
      api-key: ${OPENAI_API_KEY}

a2ui:
  web:
    runtime:
      generation-mode: dynamic   # or template (frozen LLM select+fill)
```

Auto-configuration exposes `/a2ui/surface/stream`, `POST /a2ui/actions`, and
`GET /a2ui/catalogs/basic` when the web starter is on the classpath.

## 2. Register a small catalog contribution

Production apps define catalogs that match their design system
([registering catalogs](registering-catalogs.md)). Start by extending the
vendored **basic** catalog with planner few-shots (and optional component
schemas):

```java
@Configuration
public class ProductCatalogConfiguration {

    @Bean
    public A2UiCatalogContribution productCatalogContribution() {
        return new A2UiCatalogContribution() {
            @Override
            public String catalogId() {
                return A2UiCatalogIds.BASIC_V1;
            }

            @Override
            public Map<String, Map<String, Object>> componentSchemas() {
                return Map.of(); // optional: add types here when your FE ships them
            }

            @Override
            public String examplesText() {
                return """
                    Use v1.0 shapes only: Text variant caption or body;
                    Button.action is an object with event.name and event.context;
                    bind fields with {"@path":"/field"} in context.

                    Example components array (every child id is also an entry):
                    [
                      {"id":"root","component":"Column","children":["title","body","submitBtn"]},
                      {"id":"title","component":"Text","text":"Review","variant":"caption"},
                      {"id":"body","component":"Text","text":"Confirm details","variant":"body"},
                      {"id":"submitBtn","component":"Button","child":"submitLbl",
                       "action":{"event":{"name":"confirm","context":{"note":{"@path":"/note"}}}}},
                      {"id":"submitLbl","component":"Text","text":"Confirm","variant":"body"}
                    ]
                    """;
            }
        };
    }
}
```

Negotiate the same `catalogId` from the client:

```json
"metadata": {
  "a2uiRendererCapabilities": {
    "1.0": {
      "supportedCatalogIds": [
        "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
      ]
    }
  }
}
```

## 3. Register one template spec (for template mode or host assemble)

Register a fixed tree when a layout is known ([authoring templates](authoring-templates.md)):

```java
@Bean
public A2UiTemplateCustomizer confirmCardCustomizer() {
    return builder -> builder.register(confirmCardDefinition());
}

private static A2UiTemplateDefinition confirmCardDefinition() {
    A2UiSurfaceSpec spec = confirmCardSpec();
    return new A2UiTemplateDefinition(
            "confirm-card",
            "Caption + body confirmation card",
            spec.requiredSlots(),
            spec.optionalSlots(),
            ProductCatalogConfiguration::confirmCardSpec);
}

private static A2UiSurfaceSpec confirmCardSpec() {
    return A2UiFixedSurfaceSpec.builder("confirm-card", "root")
            .requiredSlots("title", "body")
            .components(ProductCatalogConfiguration::confirmCardComponents)
            .build();
}

private static List<A2UiMessage.ComponentDefinition> confirmCardComponents(Map<String, String> slots) {
    return List.of(
            new A2UiMessage.ComponentDefinition(
                    "root", "Column",
                    Map.of("children", List.of("title_txt", "body_txt"))),
            new A2UiMessage.ComponentDefinition(
                    "title_txt", "Text",
                    Map.of("text", Map.of("@path", "/title"), "variant", "caption")),
            new A2UiMessage.ComponentDefinition(
                    "body_txt", "Text",
                    Map.of("text", Map.of("@path", "/body"), "variant", "body")));
}
```

Host **`assemble`** (no model) for checkout-like steps:

```java
List<A2UiMessage> messages = assemblyService.assemble(
        "confirm-card",
        surfaceId,
        A2UiCatalogIds.BASIC_V1,
        Map.of("title", "Payment method", "body", "Card ending 4242"));
```

Return those messages from SSE or an action handler ack — same validation as
dynamic compose.

## 4. Stream dynamic (unknown structure)

```bash
curl -N -X POST http://localhost:8080/a2ui/surface/stream \
  -H 'Content-Type: application/json' \
  -H 'Accept: text/event-stream' \
  -d '{
    "content": "Capture remaining migration notes",
    "context": { "instructions": "Use Text variant caption for labels." },
    "metadata": {
      "a2uiRendererCapabilities": {
        "1.0": {
          "supportedCatalogIds": [
            "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"
          ]
        }
      }
    }
  }'
```

A successful stream emits **v1.0** envelopes, then `event:done`:

1. `createSurface` with `catalogId`
2. `updateComponents` (flat list; root id `"root"`)
3. `updateDataModel` when the tree binds paths
4. `event:done`

Failures are fail-fast: `event:error` with `errorCode` (for example
`A2UI_VALIDATION_FAILED`). There is no silent fallback surface.

### v1.0 shapes to keep in catalogs and few-shots

| Topic | v1.0 rule |
| ----- | --------- |
| Data binding | `{"@path":"/notes"}` on component props or `event.context` |
| User actions | `action` is an **object**: `{"event":{"name":"…","context":{…}}}` |
| Text | `variant` is **`caption`** or **`body`** |
| Button label | `child` points to a sibling `Text` id in the same `components` array |

## 5. Stream template mode (frozen capability)

Switch generation mode (app-wide), not per request:

```yaml
a2ui:
  web:
    runtime:
      generation-mode: template
```

With templates registered, the same `POST /a2ui/surface/stream` body asks the
model to **select** a spec id and fill slots. Prefer host **`assemble`** when
you already know the spec id — no model call.

Template mode is optional smoke in this repository’s showcase (needs a provider key):

```bash
mvn -pl apps/be-transform-showcase -am -DskipTests -B -ntp package
export OPENAI_API_KEY=...
java -jar apps/be-transform-showcase/target/a2ui-showcase-host-*.jar \
  --spring.profiles.active=template
```

## 6. Prove outputs in this repository (no new sample app)

The showcase host already implements catalog contribution, template specs, mixed
assemble + compose, and v1.0 SSE. From a clean clone on port **5001**:

**Catalog (your registration is merged into basic at runtime):**

```bash
curl -s http://localhost:5001/a2ui/catalogs/basic | jq -r .catalogId
# https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json
```

**Host-assembled step (checkout-style, $0):**

```bash
curl -s http://localhost:5001/api/demo/records/mig-311/open | jq '.caption, .messages[0].version'
# "Layout was not generated."
# "1.0"
```

**Dynamic compose without a provider key** (keyless profile):

```bash
mvn -pl apps/be-transform-showcase -am -DskipTests -B -ntp package && \
java -jar apps/be-transform-showcase/target/a2ui-showcase-host-*.jar \
  --spring.profiles.active=keyless
```

In another shell:

```bash
curl -N -X POST http://localhost:5001/a2ui/surface/stream \
  -H 'Content-Type: application/json' \
  -H 'Accept: text/event-stream' \
  -d '{"content":"Show the keyless surface","metadata":{"a2uiRendererCapabilities":{"1.0":{"supportedCatalogIds":["https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"]}}}}'
```

Expect `event:createSurface`, `event:updateComponents`, surface text
`Keyless showcase`, and `event:done` — all v1.0 envelopes.

**Template mode** needs a provider key on the default showcase profiles; see
section 5.

## Next reading

* [Golden-path cookbook](golden-path-cookbook.md) — full product loop  
* [Hosting actions](hosting-actions.md) · [Flow recompose](flow-recompose.md)  
* [Registering catalogs](registering-catalogs.md) · [Authoring templates](authoring-templates.md)  
* [REST API](../rest-api.md) · [Dynamic generative UI](dynamic-generative-ui.md)