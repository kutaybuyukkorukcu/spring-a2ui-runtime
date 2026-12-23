# spring-a2ui

A Spring GenUI backend **runtime** for catalog-bounded A2UI surfaces in a product the builder owns.

## Language

**Runtime**:
The in-process engine that composes, validates, streams, fails fast, and routes actions. Starters, SPIs, and docs are batteries around this engine, not a second product.
_Avoid_: platform (as what we are)

**Surface**:
A catalog-bounded A2UI tree streamed as envelopes. How it was born (compose vs assemble) is not visible on the wire.
_Avoid_: HTML blob, page, island

**Page region**:
A host-owned area on a page the builder already ships where their renderer mounts a surface (`surfaceId`). A placement of the same pipe as a process **step** or a bubble in *their* chat. The runtime does not define a slot API ([ADR 009](docs/adr/009-no-runtime-slot-layer.md)).
_Avoid_: island, frontend-islands, HTML slot; **slot** for page placement (reserve **slot values** for the template fill map)

**Compose**:
The model builds this case’s tree from the active catalog (dynamic mode). For unknown structure.
_Avoid_: generate the page, open HTML

**Assemble**:
The host builds a known tree in Java from a registered spec and slot values, with no model call. Same validator and wire as compose.
_Avoid_: HTML template, Thymeleaf, mixing two UIs

**Template spec**:
A host-registered A2UI tree with named slot values (`title`, `body`, …). Used by host assemble and, optionally, by template **mode**.
_Avoid_: calling the spec “template mode”

**Template mode**:
Frozen compose path: the LLM selects a registered spec and fills slot values, then the runtime assembles. Not the default. Prefer host assemble when the spec id is already known.
_Avoid_: treating template mode as the $0 ack path

**Caller scope**:
The identity bucket on a process-local ingress replay key. Default is the servlet principal name, or the unauthenticated anonymous scope when the request has no principal. A principal named `anonymous` is a named caller. Replay is a retry of that caller's action or function call.
_Avoid_: treating an idempotency key as process-wide across users
