# Thin slot layer

**Status:** implemented on `cursor/thin-slot-layer-969b`  
**Branch:** `cursor/thin-slot-layer-969b`  
**Decision:** [ADR 009](../adr/009-slot-compose-constraints.md)

## In

- `A2UiSlotDeclaration` (id, allowed catalog subset, shape hint, data, optional template id)
- Stream request `slotId` or inline `slot`
- Prompt guidance + digest restricted to the subset
- Fail-fast `COMPONENT_NOT_ALLOWED` outside the subset
- Slot data bind into `updateDataModel`
- Requests without a slot unchanged

## Out

- agent-starter, data-model sync, decisions API, Responses API
- Release / version bump
- Showcase change (keyless path stays the same)
- Host `assemble` Java API
- FE redesign

## Done

- Behavior tests with a stubbed model
- Guide, REST API, BACKLOG, ADR 009
