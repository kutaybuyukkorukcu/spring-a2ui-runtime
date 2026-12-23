# ADR 009: Slot compose constraints

| Status | Accepted |
|--------|----------|
| Date | 2026-12-20 |
| Deciders | spring-a2ui maintainers |
| Complements | [ADR 002](002-in-product-surfaces.md) (slot is a page placement) · [ADR 003](003-catalog-scoped-fail-fast.md) (this catalog) · [ADR 006](006-prompt-first-generation.md) (one validation retry) · [ADR 007](007-progressive-rendering.md) (commit-on-emit) |

## Context

ADR 002 named a **slot** as a region on a page the builder already ships. Hosts still had to put those constraints in free-form `context.instructions` or `preferredComponents`. Those fields are hints. Catalog validation still accepted any type in the active catalog.

A slot is a placement. It is not a new product, not a wrapper around compose, and not a second transport.

## Decision

**A slot declaration is a compose constraint on the existing stream request.**

The host declares:

- `id`
- `allowedComponents` — a non-empty subset of the negotiated catalog
- optional `shape` hint
- optional `data` to bind
- optional `templateId` hint

The stream request accepts either `slotId` (a host-registered `A2UiSlotDeclaration` bean) or an inline `slot` object. Both may be present: registered defaults, then inline fields overlay. Requests that omit both behave as today.

The runtime turns that declaration into:

1. **Prompt guidance.** The planner digest is restricted to the allowed subset (`A2UiCatalogRegistry.renderPlannerDigest`). Context hints name the slot, the allowed types, and any shape, template, or data keys.
2. **Fail-fast membership.** After catalog validation, a component type outside the subset fails with the existing `COMPONENT_NOT_ALLOWED` SSE error. The same check runs on progressive per-component validation before emit.
3. **Data bind.** Slot `data` is merged into `updateDataModel`. Host keys win over planner keys with the same name.

The host still owns placement and rendering. Envelope names, HTTP routes, and generation modes stay the same.

**Retry.** `COMPONENT_NOT_ALLOWED` is not `A2UI_VALIDATION_FAILED`, so [ADR 006](006-prompt-first-generation.md) does not retry the planner. After the first surface envelope, [ADR 007](007-progressive-rendering.md) still skips retry.

**Invalid declarations** (unknown `slotId`, missing `id`, empty `allowedComponents`, a type that is not in this catalog) fail before the model call with `TRANSFORM_FAILED`.

## Consequences

- `preferredComponents` stays a hint. A slot allow-list is the hard subset.
- Template **slot values** (`title`, `body`) stay a different word from a page **slot**.
- Host `assemble` is unchanged unless a later change passes a slot into that Java API.
- Shape and `templateId` are prompt hints. The runtime does not measure pixels and does not switch a dynamic request onto assemble.
- A later rewrite of request context, including the optional facts hop, keeps `slotId` and the resolved slot. `A2UiSurfaceRequest.withContext` copies those fields.

## Rule trace

| Rule | Test |
|------|------|
| A request without a slot still streams the stubbed surface. | `A2UiSlotStreamIntegrationTest.requestWithoutSlotStillStreamsTheStubbedSurface` |
| Output that uses a catalog type outside the slot subset fails with `COMPONENT_NOT_ALLOWED` and does not retry. | `A2UiSlotStreamIntegrationTest.slotRejectsComponentsOutsideTheAllowedSubsetWithoutRetry` |
| Slot data binds into `updateDataModel`. | `A2UiSlotStreamIntegrationTest.slotDataBindsIntoTheSurfaceDataModel` |
| `slotId` loads a registered declaration. | `A2UiSlotStreamIntegrationTest.slotIdLoadsTheRegisteredDeclarationAndBindsItsData` |
| Every `A2UiSurfaceService` constructor resolves the slot before the runtime. A missing resolver cannot be stored. | `A2UiSurfaceServiceTest.legacyConstructorRejectsUnknownSlotIdBeforeTheRuntime` |
| The facts hop keeps `slotId` and the resolved slot when it rewrites context. | `A2UiFactsHopTest.factsHopKeepsTheResolvedSlot` |

## References

- [Slots](../guides/slots.md)
- [REST API](../rest-api.md)
- [ADR 002](002-in-product-surfaces.md)
