# Slots

A **slot** is a region on a page you already ship. Your renderer mounts the
surface there. The runtime does not place widgets and does not own page chrome.
Identity: [ADR 002](../adr/002-in-product-surfaces.md). Constraint contract:
[ADR 009](../adr/009-slot-compose-constraints.md).

A slot declaration tells compose which catalog types this region may use, what
data to bind, and optional shape or template hints. It is not a new endpoint
and not a second generation mode.

## Declare a slot

Register an `A2UiSlotDeclaration` bean when the same region is reused:

```java
@Bean
A2UiSlotDeclaration kpiCardSlot() {
    return new A2UiSlotDeclaration(
            "kpi-card",
            List.of("Column", "Text"),
            "card",
            Map.of("caseId", "C-9"),
            null);
}
```

Or send the declaration inline on the stream request.

## Stream into the slot

Reference a registered slot:

```json
{
  "content": "Show the KPI for this case",
  "slotId": "kpi-card"
}
```

Or send the spec inline:

```json
{
  "content": "Show the KPI for this case",
  "slot": {
    "id": "kpi-card",
    "allowedComponents": ["Column", "Text"],
    "shape": "card",
    "data": { "caseId": "C-9" }
  }
}
```

`slotId` and `slot` may both be present. Registered fields are the defaults;
inline fields overlay them. `slot.id` must match `slotId` when both ids are set.

Requests that omit both fields behave as they do today.

When the optional agent-starter facts hop appends tool results to `context.instructions`, the resolved slot stays on the request. Compose still sees the subset.

## What the runtime does

1. Restricts the planner digest to `allowedComponents`.
2. Adds prompt guidance for the slot id, allowed types, shape, template hint,
   and data keys.
3. After catalog validation, rejects a component type outside the subset with
   SSE `event: error` and `COMPONENT_NOT_ALLOWED`. That code is not retried
   ([ADR 006](../adr/006-prompt-first-generation.md),
   [ADR 007](../adr/007-progressive-rendering.md)).
4. Merges slot `data` into `updateDataModel`. Host keys win on a name clash.

`context.preferredComponents` remains a hint. It does not restrict the catalog.

Unknown `slotId`, a missing `id`, an empty `allowedComponents` list, or a type
that is not in the negotiated catalog fails before the model call with
`TRANSFORM_FAILED`.

## What you still own

Placement, the renderer, and the write path. Known layouts still belong in
host `assemble` ([ADR 002](../adr/002-in-product-surfaces.md)). Template
**slot values** (`title`, `body`) are the fill map for a registered spec, not
this page slot.

See [REST API](../rest-api.md) for the request fields.
