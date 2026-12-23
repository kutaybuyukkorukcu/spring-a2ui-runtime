# ADR 008: No runtime slot layer

| Status | Accepted (decided not to build) |
|--------|--------------------------------|
| Date | 2026-12-23 |
| Deciders | spring-a2ui owner |
| Complements | [ADR 002](002-in-product-surfaces.md) (in-product surfaces; host-owned placement) |
| Related | Closed unmerged [PR #93](https://github.com/kutaybuyukkorukcu/spring-a2ui-runtime/pull/93) (`slotId` / inline `slot` with `allowedComponents` + `data`) |

## Context

[ADR 002](002-in-product-surfaces.md) positions in-product surfaces as catalog-bounded regions in a product the host already ships. A closed branch explored a **runtime slot layer**: request fields such as `slotId` or an inline `slot` object carrying per-region `allowedComponents` and `data`, enforced inside spring-a2ui.

That layer would duplicate mechanisms the A2UI protocol already provides and would imply the runtime owns page layout, which we explicitly do not.

## Decision

**We will not ship a runtime slot layer.** PR #93 stays closed and unmerged. Docs and the public promise must not describe a runtime slot API, `slotId`, or inline `slot` metadata as product behavior.

### A2UI spec (existing)

Per-region narrowing already lives in catalogs on the wire:

- **`createSurface.catalogId`** — which catalog schema validates this surface.
- **Client `a2uiClientCapabilities.supportedCatalogIds`** — which catalogs the renderer accepts.
- **`inlineCatalogs`** — optional catalog subsets the client or host supplies for negotiation.

Placement is **`surfaceId`** (and the host UI that mounts the renderer). The A2UI spec does not define a spring-a2ui `slot` field for page regions.

### Our design choice

- **Placement is host-owned.** The host app chooses where a surface appears (process step, page region, chat bubble) and mints `surfaceId`; spring-a2ui composes, validates, streams, and routes actions for that surface. We do not model page chrome or region geometry.
- **A parallel runtime `slot` field would be a non-standard duplicate** of catalog-scoped validation and client negotiation already expressed through `catalogId` and catalog registration ([ADR 003](003-catalog-scoped-fail-fast.md)).

### If per-region constraints return

Build them on **A2UI catalogs**, not a new wire field:

- Treat a page region as a **catalog subset** with its own `catalogId` (host-registered via `A2UiCatalogContribution`), plus honoring client `supportedCatalogIds` and `inlineCatalogs` when negotiated.

Product language for page placement is **page region** / **host-mounted surface**, not a runtime **slot** API. Template SPI **slot values** (`title`, `body`, …) remain the template fill map — a different word ([CONTEXT.md](../../CONTEXT.md)).

## Consequences

- [ADR 002](002-in-product-surfaces.md) page-placement wording is amended to **page regions**; template slot values unchanged.
- BACKLOG records this under decided-not-to-do.
- Implementation work for `slotId` / inline `slot` on the stream request is out of scope unless a future ADR reopens the question on A2UI-catalog grounds only.

## References

- [A2UI — defining your own catalog](https://a2ui.org/guides/defining-your-own-catalog/)
- [Registering catalogs](../guides/registering-catalogs.md)
- [ADR 002](002-in-product-surfaces.md) — in-product surfaces identity