# A2UI v1.0 Current: diff against the 3.0.0-SNAPSHOT line

| Field | Value |
|-------|-------|
| Status | Research. No code or schema change in this plan's PR |
| Date | 2026-11-28 |
| Branch | `cursor/a2ui-v1-current-diff-ffc8` (this doc). The re-pin stack gets its own branches |
| Today's pin | `a2ui-project/a2ui` at [`825beac`][pin-old] (2026-10-30), recorded in `packages/a2ui-runtime-core/src/main/resources/META-INF/a2ui/v1/PIN` |
| Proposed pin | [`7a776e7a476b61215ec68c6511f3b8f1921d6e24`][pin-new] (2026-11-23) |
| Decisions it feeds | [ADR 004](../adr/004-action-and-function-identity.md) amendment, [ADR 005](../adr/005-verification-framework.md) risk tiers |

spring-a2ui is a Spring runtime that turns AI output into deterministic UI built from the team's own catalog. It composes, validates, streams, fails fast, and routes actions. A2UI is the wire format we emit today. This plan records what the official A2UI v1.0 release changed after our pin, and how the `3.0.0` line moves to it.

## In, out, done

**In.** The release pin and why. Every difference between our code and the official v1.0, with a source, a file, an impact, and a proposed change. v1.0 features we do not support, marked must-have for `3.0.0` or later. The ADR 004 rules that hold and the ones that need an amendment. The web renderer situation. A stacked-PR split with ADR 005 risk tiers. Open questions.

**Out.** Code, schema, fixture, or test changes. Running `mvp-demo-host` or `mvp-demo-fe` (`.cursor/rules/work-lanes.mdc`). The `3.0.0` Maven Central cut.

**Done when.** The owner answers the open questions, and the first re-pin PR opens against this plan. When the stack is on `main`, fold this file into the ADR 004 amendment and the migration guide, then delete it (`.cursor/rules/docs-plans.mdc`).

## Method

- Upstream repository: cloned `github.com/a2ui-project/a2ui` at `main` = [`36725ee`][up-head] (2026-11-25), and diffed `specification/v1_0/` and `catalogs/basic/v1/` from `825beac` to the proposed pin. There are 17 spec-touching commits in that range.
- Site: read the [v1.0 spec][site-spec], the [evolution guide][site-evo], [messages][site-messages], [actions and functions][site-actions], [SDKs][site-sdks], and [`versions.json`][site-versions] on 2026-11-28. The live pages match the repository text: the spec page says "Status: Current" and uses `@checks`.
- Packages: `npm view` and `npm pack` of `@a2ui/web_core` and `@a2ui/react` 0.16.1, plus their `CHANGELOG.md` files at the pin ([web_core][wc-changelog], [react][react-changelog]).
- Schema probe: a Python `jsonschema` (Draft 2020-12) run that validates hand-built `createSurface` messages against the vendored schemas at both commits. The results are in the PR body. The probe file is not committed.
- Our side: ADR 001 to 005, `docs/`, `BACKLOG.md`, the vendored files under `META-INF/a2ui/`, and the Java that emits, parses, or validates v1.0. A read-only subagent mapped the code. I re-read every file this plan cites.

## Release pin

**Re-pin to [`7a776e7a4`][pin-new]**, the commit `chore(release): bump npm package versions for release` ([#4373][pr-4373]). Reasons:

1. **There is no v1.0 tag or release object.** `git tag` and `gh release list -R a2ui-project/a2ui` show only per-SDK tags (`python/a2ui-core/v0.7.1`, `v0.12.0+swift`, `cli-v0.5.0`). The protocol version status lives in [`specification/versions.json`][site-versions], which says `"v1.0": "current"`.
2. **The spec JSON has not changed since the last breaking change.** `specification/v1_0/json/`, `catalogs/basic/v1/catalog.json`, and `specification/v1_0/test/` are byte-identical across [#4044][pr-4044] (`24d1bf9`, merged 2026-11-11), the proposed pin, and upstream `main` at `36725ee`.
3. **It is the commit that the published web packages come from.** It sets `@a2ui/web_core` and `@a2ui/react` to `0.16.1`, both published to npm on 2026-11-23. The schemas inside the `@a2ui/web_core@0.16.1` tarball (`src/v1_0/schemas/`) are semantically equal to the repository files at this commit. Our vendored schemas and the frontend's renderer then come from one source.
4. **Pinning `24d1bf9` ([#4044][pr-4044]) gives the same JSON** but no released renderer was built from it. Pinning `main` floats, and ADR 004 says "does not float `main`".

One spec change landed after the pin: [#4336][pr-4336] (`1dbe86a`, 2026-11-24) checks nested `@call` objects inside `callRendererFunction` arguments against the agent caller boundary. It changes prose in `a2ui_protocol.md` and `a2ui_custom_functions.md` only, and it is listed under "Unreleased" in the web_core changelog. We adopt its rule (row F3) without moving the pin.

### Release date: the docs and the repository disagree

The brief says v1.0 shipped on 11 Nov 2026. The repository shows two dates:

- [#3999][pr-3999] marked v1.0 "current" and the spec "stable". It merged on 2026-11-06 (UTC). From that commit, `specification/v1_0/README.md` says "Breaking changes go into a future major version."
- [#4044][pr-4044], a `feat!` change that renames four component keys, merged on 2026-11-11, after the spec was declared stable.

So 11 Nov is the date of the last breaking schema change, not the date of the status change. Nothing on the site states a release date.

## Differences

Impact values: **wire** (a v1.0 schema or the official renderer rejects or misreads what we send or accept), **behavior** (wire stays valid, observable behavior changes), **docs** (text only).

"Ours" paths are relative to the repository root. `core` means `packages/a2ui-runtime-core/src/main`. `web` means `packages/a2ui-runtime-spring-web-starter/src/main`.

### Component keys and catalog

The [schema probe](#method) at `825beac` accepts bare `checks`, `catalogId`, and `accessibility` on a component and rejects the `@` forms. At the proposed pin it does the reverse, and it rejects a component that carries both. Upstream renderers and core SDKs still read a legacy bare key when the component schema does not declare that name, but agent SDKs emit only the `@` keys ([evolution guide §2.9][evo-29]).

| # | Official v1.0 | Ours today | Impact | Proposed change |
|---|---------------|------------|--------|-----------------|
| W1 | Component `checks` is `@checks` ([#4044][pr-4044], [§2.9][evo-29]) | `A2UiCatalogRegistry.flattenComponentSchema` injects `checks` into the tool and validation schema (`core/java/.../catalog/A2UiCatalogRegistry.java`). Vendored `core/resources/META-INF/a2ui/v1/common_types.json` defines `Checkable.checks`. Fixtures `META-INF/a2ui/fixtures/09_login-form.json` and `contact_form_example_test.json` use `checks` | Wire | Re-vendor. Inject `@checks`. In the compose normalizer, rename a model's bare `checks` to `@checks` only when the component schema does not declare `checks` (the upstream dual-read rule). Emit only `@checks` |
| W2 | Component `catalogId` is `@catalogId`. `createSurface.catalogId` and `FunctionCall.catalogId` stay bare ([§2.9][evo-29]) | `flattenComponentSchema` injects `catalogId`. `A2UiAssembleGate` reads `component.properties().get("catalogId")` to pick the catalog for nested `@call` checks (`web/java/.../service/A2UiAssembleGate.java`) | Wire and behavior. After the rename, assemble would check a component's functions against the surface catalog instead of its override | Inject and read `@catalogId`. Leave the surface and function-call keys alone |
| W3 | Component `accessibility` is `@accessibility` ([§2.9][evo-29]). The spec tells renderers to map it to the UI framework's accessibility APIs, such as `aria-label` on the web ([spec, accessibility][spec-pin]) | Not in the flattened schema. `flattenComponentSchema` merges inline `allOf` parts but does not follow the `$ref` to `ComponentCommon`, and it defaults `additionalProperties` to `false`. A model that sends `accessibility` fails validation today | Behavior. Our surfaces cannot carry accessibility labels | Add `@accessibility` (the `AccessibilityAttributes` shape) to the flattened view |
| W4 | Component `metadata` is `@metadata` with UAX #31 `extensions` keys ([§2.9][evo-29]) | Not in the flattened schema. Same rejection as W3 | Behavior | Add `@metadata` to the flattened view. Hosts can set it in assembled trees |
| W5 | `TextField.value` is required ([#3868][pr-3868], [§2.2][evo-22]) | Vendored `catalog.json` requires only `component` and `label`. `A2UiMessageValidatorTest` and `A2UiDynamicAssemblyServiceTest` build label-only TextFields and expect them to pass. `docs/guides/migrating-to-v1.0.md` says "`value` is optional". Prompt rules in `core/resources/META-INF/a2ui/catalogs/basic/rules.txt` already say to bind `value` | Wire. After the re-pin, a model TextField without `value` fails validation and costs a retry | Re-vendor. Change the two tests to expect `MISSING_REQUIRED_PROP`. Fix the guide row. Keep the prompt rule |
| W6 | Component `id` MUST be a UAX #31 identifier: `user_card` is valid, `user-card` is not ([spec, component structure][spec-pin]). JSON Schema does not encode the rule. `@a2ui/web_core` 0.16.1 `PayloadValidator.validateComponent` rejects a non-identifier id on every v1.0 surface, with or without a validation config | No check on component ids. Showcase templates mint `title-txt`, `approve-btn`, `service-field` (`apps/be-transform-showcase/.../config/ShowcaseTemplateConfiguration.java`). Guides use `"sourceComponentId": "btn-approve"` (`migrating-to-v1.0.md`, `hosting-actions.md`) | Wire, against the official web renderer. This rule was already in the prose at `825beac`, so it is an old gap that the new renderer now enforces | Fail fast in compose and assemble on a non-identifier id. Rename the showcase ids. Add one prompt rule. Fix the guide examples |
| W7 | `createSurface.theme` is invalid ([#3799][pr-3799]: "A v1.0 `createSurface` that carries `theme` is invalid") | `A2UiMessage.CreateSurface` has a `theme` field and `A2UiSurfaceBuffer` stores it. No main or test code sets it | None on the wire today. The public record allows an invalid message | Delete the field. The type then cannot hold the bad state (`.cursor/rules/guardrails.mdc`, step 1). It is public API, so it goes before `3.0.0` |
| W8 | Unknown single-`@` keys in dynamic objects are rejected. A literal leading `@` is escaped as `@@` ([evolution guide §1][evo-pin]). Code name `INVALID_RESERVED_KEY` ([§2.9][evo-29]) | No check. Unknown keys inside dynamic values reach the renderer | Behavior. The renderer rejects what we streamed | Later. Add an assemble check that names the key |
| C1 | Basic catalog `instructions` examples use `@checks`. `regex.pattern` describes the A2UI regex dialect ([#3820][pr-3820]) | Vendored copies are the `825beac` text, in two places: `META-INF/a2ui/v1/catalog.json` and `META-INF/a2ui/catalogs/basic/catalog.json` | Wire, through the prompt. If the instructions text moves before W1, the planner is told to send `@checks` and our validator rejects it | Re-vendor both copies in the same PR as W1 |
| C2 | Example files renamed: `09_login-form.json` is now `login-form.json`, `00_simple-text.json` is now `scaffold-simple-text.json` ([#4093][pr-4093]) | `META-INF/a2ui/fixtures/` keeps the old names | Docs | Rename on re-vendor so the provenance stays findable |
| C3 | New official cases: `checkable_components.json`, `button_checks.json`, `initial_state_validation.json`, `function_catalog_validation.json`, `agent_capabilities.json` ([test cases][cases-pin]) | `A2UiV1ConformanceTest` runs `renderer_messages`, `function_response`, `call_agent_function_message`, `call_function_message`, and `contact_form_example.jsonl` | Behavior of our test gate only | Vendor `checkable_components`, `button_checks`, and `initial_state_validation`. They cover shapes we emit. Skip `agent_capabilities` until we advertise capabilities |
| C4 | Catalog validation rejects non-UAX #31 component type names and the reserved `Surface` component name ([sdks_spec][sdks-pin]) | `A2UiCatalogFunction.fromDefinition` checks function names, argument keys, and `requiresUserActivation` with a non-`rendererOnly` caller. Component type names and `Surface` are not checked when a host registers a catalog | Behavior. A host catalog loads, then the renderer rejects it | Later. Fail at startup in `A2UiCatalogRegistry` |
| C5 | `IndexSystemFunction` declares `"returnType": "number"` ([#4025][pr-4025]) | Vendored `common_types.json` lacks it | None expected. Catalog functions already carry `returnType` and the validator tolerates it | Re-vendor. Confirm `A2UiV1ConformanceTest` stays green |

### Functions and actions

| # | Official v1.0 | Ours today | Impact | Proposed change |
|---|---------------|------------|--------|-----------------|
| F1 | A renderer with no local implementation routes the call to the agent with `callAgentFunction`. That includes a schema-only function with the default `rendererOnly`. "That value only forbids the agent from calling the function with `callRendererFunction`" ([#3735][pr-3735], [spec, callAgentFunction][spec-pin]). The renderer MUST NOT dispatch `agentOnly` or an unactivated `requiresUserActivation` function | ADR 004: `callAgentFunction` for a `rendererOnly` function is `INVALID_FUNCTION_CALL`, and an `A2UiAgentFunction` bean whose catalog entry is not `rendererOrAgent` fails startup (`web/java/.../service/A2UiAgentFunctionRegistry.java`, `classify`) | Behavior and public API. Our startup rule is stricter than the spec. A host that declares an agent-run function with the default caller cannot register it | ADR 004 amendment. See [open question 1](#open-questions-for-the-owner) |
| F2 | The renderer MUST set `callFunction.catalogId` on `callAgentFunction`, even when the call relied on the surface default ([#3735][pr-3735]). The JSON Schema still marks it optional | `A2UiAgentFunctionRegistry.resolveWithoutCatalog` applies the ADR 004 rules for an omitted `catalogId` | Docs for a conforming renderer. The fallback still runs for a renderer that omits it | Keep the fallback. State in ADR 004 that conforming renderers always send `catalogId`. See [open question 2](#open-questions-for-the-owner) |
| F3 | Nested `@call` objects and `${...}` calls inside `callRendererFunction` arguments are checked against the agent caller boundary. A nested `rendererOnly` or `requiresUserActivation` call makes the renderer answer `INVALID_FUNCTION_CALL` ([#4336][pr-4336], after the pin) | `A2UiRendererCallGuard` checks only the top-level function before the frame is sent (`web/java/.../service/A2UiRendererCallGuard.java`) | Behavior. ADR 004 promises "emitting `rendererOnly` fails before the frame is sent", and a nested call escapes that check | Walk `args` and reject before sending, with the same error the top-level check uses |
| F4 | Non-system calls inside `formatString` `${...}` resolve against the catalog of the enclosing `formatString`. `${@index()}` stays catalogless ([#4028][pr-4028]) | `A2UiAssembleGate` walks `@call` maps. It does not parse `${...}` text | Behavior. A function inside a template string is not checked at assemble | Later. Parse `${...}` calls at assemble and resolve them with this rule |
| F5 | `agentOnly` inside a component binding, check, or action is rejected (`@a2ui/web_core` 0.16.0, [#4008][pr-4008]) | `A2UiAssembleGate` rejects `agentOnly` with `INVALID_FUNCTION_CALL` | None | Keep |
| F6 | The `regex` dialect and a static safety check. Unsafe patterns fail with `EXPRESSION_ERROR` ([#3854][pr-3854], [#3799][pr-3799]) | We do not evaluate `regex` | None. The renderer runs the function | Later. Reject a literal `pattern` that fails the safety check at assemble |
| F7 | `DynamicBoolean` coercion for strings, numbers, `null`, objects, and arrays ([#3850][pr-3850]) | Not evaluated by us | None. Renderer-only | None |
| F8 | Failure recovery: the renderer reports `EXPRESSION_ERROR` with `functionCallId`, or `EXECUTION_ERROR` with `surfaceId` ([#3799][pr-3799]) | `A2UiRendererToAgentParser.parseError` accepts any code with exactly one of `surfaceId` or `functionCallId`, and the POST acknowledges it with HTTP 200 | None | List the two codes in `docs/rest-api.md` |
| F9 | `@a2ui/web_core` 0.16.1 adds `action.catalogId` to the outbound `action` when the event names one (`src/processing/outbound-envelope.js`). The `renderer_to_agent.json` `action` object does not declare `catalogId` and does not forbid extra keys | `A2UiRendererToAgentParser.parseAction` ignores unknown keys, so the value is dropped | None. ADR 003 infers the response catalog from the first `createSurface` | Keep ignoring it. Add one sentence to ADR 004 |
| F10 | Actions MUST send a fresh `callAgentFunction` each time. Reactive bindings MAY share one in-flight call and cache the answer per surface ([#3735][pr-3735]) | Dedupe key `(surfaceId, functionCallId)` | None. A fresh call has a fresh id | Keep |

### Envelopes, transport, and versioning

| # | Official v1.0 | Ours today | Impact | Proposed change |
|---|---------------|------------|--------|-----------------|
| T1 | Envelope `version` is `"1.0"` ([#3726][pr-3726]) | `A2UiProtocol.SUPPORTED_VERSION = "1.0"`. `"v1.0"` is `UNSUPPORTED_VERSION` | None | Keep. The schema const is `"1.0"` |
| T2 | A list of agent→renderer messages is `agent_to_renderer_list.json`, a JSON array | `POST /a2ui/actions` returns a JSON array of envelopes | None | Keep |
| T3 | Capabilities are version-keyed, for example `{"1.0": {"supportedCatalogIds": [...]}}`, and carried in transport metadata. Negotiation is optional when one party owns both sides ([messages][site-messages]) | `A2UiSurfaceRequest.a2uiClientCapabilities` carries `supportedCatalogIds` and `inlineCatalogs` without a version key, in our own request body | None. The request body is ours, not A2UI transport metadata | Later. Optional interop adapter |
| T4 | Agent capabilities (`agent_capabilities.json`), with `supportedCatalogIds` optional. The A2A extension puts the inner `1.0` object in Agent Card `params` ([A2A extension][a2a-pin]) | Not present | None | Later. Demand-gated A2A bridge |
| T5 | With `sendDataModel: true`, the renderer attaches `a2uiRendererDataModel` in transport metadata on every message ([messages][site-messages]) | `docs/rest-api.md` says to "attach the surface data model as transport metadata". The POST body is exactly one envelope (`maxProperties: 2`), and no header or wrapper is defined | Docs. The guide asks clients for something we have no place for | Later. Pick a carrier (header or wrapper object), or drop the sentence. See [open question 4](#open-questions-for-the-owner) |
| T6 | MIME type `application/a2ui+json`, in A2A `DataPart.metadata` ([#3603][pr-3603]) | Constant in `A2UiProtocol`. Not used on HTTP | None | Later, with the A2A bridge |

## New in v1.0 that we do not support

**Must-have for `3.0.0`.** These change the wire or a public type, so they cannot wait for a minor release.

- `@`-prefixed component keys W1 to W4, with C1 in the same change.
- `TextField.value` required (W5).
- UAX #31 component ids, enforced at compose and assemble (W6). Without it, the showcase surfaces fail in `@a2ui/web_core` 0.16.1.
- Removal of `CreateSurface.theme` (W7).
- The ADR 004 answer on `rendererOnly` agent functions (F1). Code follows the answer.
- The nested `@call` check before `callRendererFunction` is sent (F3).

**Later.**

- Reserved `@` keys and `@@` escaping (W8).
- Catalog load checks for component type names and `Surface` (C4).
- `${...}` function checks in `formatString` (F4).
- Static `regex` safety check (F6).
- Composition constraints `allowedParents` and `allowedChildren` ([evolution guide §1][evo-pin]). The basic catalog declares none. A host catalog that declares them passes our validator, and the renderer then rejects the surface with `UNALLOWED_PARENT` or `UNALLOWED_CHILD`.
- Capability objects, agent capabilities, data-model sync carrier, and the A2A MIME type (T3 to T6). These are the optional interop adapter, demand-gated per `BACKLOG.md`.
- Inference formats such as Express and Direct JSON ([roadmap][site-roadmap]). Our `renderA2Ui` tool already fills that role, so we do not plan to adopt them.

## ADR 004: what holds and what needs an amendment

**Still holds** at the proposed pin:

- Event identity is the event name. The allow-list, empty-list fail-open, 409 confirmation, and `kind`, `outcome`, `name` meter tags.
- Function identity is the record `(catalogId, @call)`.
- The envelope const is `"1.0"` (T1).
- The HTTP 200 body is a JSON array of agent→renderer envelopes (T2).
- `POST /a2ui/actions` is the only renderer→agent ingress.
- `callRendererFunction` always carries `catalogId`, and the schema still requires it.
- `@index` is a system function and cannot be registered.
- Assemble codes: unknown event `UNKNOWN_ACTION`, unknown function `UNKNOWN_FUNCTION`, `agentOnly` in a component `INVALID_FUNCTION_CALL` (F5).
- `A2UiAction` has no `catalogId` (F9 adds a note, not a change).
- Process-local idempotency and `(surfaceId, functionCallId)` dedupe (F10).

**Needs an amendment:**

1. The pin line: `825beac` becomes `7a776e7a4`.
2. The "who runs what" table, `rendererOnly` row, and the startup rule for `A2UiAgentFunction` beans (F1).
3. Ingress resolution of an omitted `catalogId`: note that conforming renderers always send it (F2).
4. "Emitting `rendererOnly` fails before the frame is sent" extends to nested `@call` and `${...}` calls in `args` (F3).
5. The browser paragraph and confirmation 5. React, Lit, and Angular are no longer "Planned", and `@a2ui/web_core` is past 0.14.0 (next section).
6. The conformance list in "Testing strategy": add the cases from C3.

## Renderer situation

A web v1.0 renderer is published now.

- The [SDKs page][site-sdks] lists `@a2ui/react`, `@a2ui/lit`, and `@a2ui/angular` with "v0.8, v0.9.1, v1.0". The old matrix URL that ADR 004 cites, `https://a2ui.org/reference/renderers/`, now redirects to that page.
- `@a2ui/web_core@0.16.1` and `@a2ui/react@0.16.1` were published to npm on 2026-11-23. web_core exports `./v1_0` and `./catalogs/basic/v1`. The React root entry is version-agnostic and no longer pulls the v0.9 code ([#4181][pr-4181]).
- With `MessageProcessorOptions.unifiedOutbound`, web_core sends a user action as `{"version": "1.0", "action": {...}}` through `toOutboundActionMessage` ([#4078][pr-4078]). That is the body `POST /a2ui/actions` accepts.
- The `@call` RPC payload fix ([#3665][pr-3665]) has been released since `@a2ui/web_core` 0.15.0 on 2026-11-02. The BACKLOG "honest gaps" text and the `@Disabled` reason on `V1WebRendererE2ETest` say it is unreleased, with 0.14.0 as the latest version. Both are stale.

**Does it unblock `V1WebRendererE2ETest`?** The package now meets the ADR 004 bar on paper: a web renderer that renders a v1.0 surface and posts an `action` that `renderer_to_agent.json` accepts. Nobody has run it against this backend. Three things in this repository still block the test:

1. `apps/fe-a2ui-demo` locks `@a2ui/react` and `@a2ui/web_core` at 0.10.0 (`package-lock.json`) and imports the `v0_9` subpaths in `App.tsx` and `types/a2ui.ts`.
2. The showcase templates mint hyphenated component ids (W6), which web_core 0.16.1 rejects.
3. ADR 005 confirmation 7 needs owner approval for Playwright for Java. A cloud agent runs the demo apps only when the owner names `mvp-demo-host` or `mvp-demo-fe`.

## Where the docs and the repository disagree

- **Release date.** The status flip is on 2026-11-06 and the last breaking schema change is on 2026-11-11 ([release date](#release-date-the-docs-and-the-repository-disagree)).
- **`callAgentFunction.catalogId`.** The prose says the renderer MUST set it ([#3735][pr-3735]). `renderer_to_agent.json` still marks it optional.
- **Component id rule.** The prose requires UAX #31 ids. The JSON Schema accepts `title-txt` (schema probe), and only the web_core code rejects it.
- **`action.catalogId`.** web_core 0.16.1 sends it. The `action` schema does not declare it, and accepts it only because the object is open (F9).
- **Accessibility linting.** At `825beac`, the protocol said "SDK linter checks MUST verify…". The current text drops that requirement ([#3799][pr-3799]). Nothing in our plan depends on it.

Our own docs drift as well. `docs/plans/README.md` lists `a2ui-v1-actions-functions.md` as "not on `main`", but `BACKLOG.md` records it as merged. `docs/plans/a2ui-v1-actions-functions.md` is still present, against `.cursor/rules/docs-plans.mdc`. The final docs PR in the stack folds both.

## Proposed stacked PRs

Each PR keeps `mvn verify` green on its own and carries its own docs edits. Tiers follow [ADR 005](../adr/005-verification-framework.md#risk-tiered-review-policy): the highest tier of any file the PR touches.

| # | PR | Scope | Tier | Why that tier |
|---|----|-------|------|---------------|
| 1 | `fix: re-pin A2UI v1.0 to 7a776e7a4 and emit @-prefixed component keys` | Re-vendor schemas, both catalog copies, fixtures, and the C3 cases. Update `PIN` and `A2UiV1ConformanceTest`. W1 to W5, C1, C2, C5. Migration guide rows for keys and `TextField.value` | 2 | Vendored schemas, catalog validation, and wire shape |
| 2 | `fix: fail fast on component ids the v1.0 renderer rejects` | W6: compose and assemble check, prompt rule, showcase id rename, guide examples. W7: delete `CreateSurface.theme`. Name the guardrail in the PR body | 2 | Public API, error codes, and catalog validation |
| 3 | `docs: amend ADR 004 for the v1.0 Current function rules` | Amendments 1 to 6, with the owner's answers to questions 1 and 2 | 0 | Docs only. The words are decided in the design lane (`.cursor/rules/work-lanes.mdc`) |
| 4 | `fix: apply the amended function caller rules` | F1 per the amendment, F3 nested check, F2 note in code docs | 2, or 3 if it touches `A2UiActionService` | Wire and error codes. ADR 005 lists `A2UiActionService` as tier 3 |
| 5 | `feat: run the showcase demo on the v1.0 web renderer` | Move `apps/fe-a2ui-demo` to `@a2ui/react` and `@a2ui/web_core` 0.16.1, enable `V1WebRendererE2ETest` | 2 | Wire behavior in the demo, a new test dependency. Runs only when the owner names `mvp-demo-fe`. Needs ADR 005 confirmation 7 |
| 6 | `docs: record the v1.0 Current re-pin and fold this plan` | BACKLOG, README, CHANGELOG, `docs/rest-api.md` (F8, T5), plans README. Delete this file | 0 | Docs only |

PR 1 and PR 2 do not depend on the ADR 004 answers and can start once this plan is accepted. PR 5 can follow PR 2 without PR 4. The `3.0.0` release cut is tier 3 and stays outside this stack.

## Open questions for the owner

1. **May a host register an agent function whose catalog entry is the default `rendererOnly`?** The spec now routes such schema-only functions to the agent (F1). Recommended: yes. Keep `agentOnly` and `requiresUserActivation` functions refused, because the renderer must not dispatch them.
2. **Keep the ADR 004 fallback for a `callAgentFunction` with no `catalogId`?** Recommended: keep it. The schema still allows the omission, and the rules already fail closed.
3. **Normalize a model's bare `checks` and `catalogId` to the `@` keys, or reject them?** Recommended: normalize in compose only, using the upstream dual-read rule, and never emit bare keys.
4. **What carries `a2uiRendererDataModel` on `POST /a2ui/actions`?** Recommended: remove the sentence from `docs/rest-api.md` for `3.0.0`, and decide when a host asks for data-model sync.
5. **Does `3.0.0` wait for the browser test (PR 5)?** Recommended: no. Ship after PRs 1 to 4, as ADR 004 confirmation 5 already allows.

[pin-old]: https://github.com/a2ui-project/a2ui/commit/825beac2813a6d0ccef3b6fb4124ad6c3c8419f0
[pin-new]: https://github.com/a2ui-project/a2ui/commit/7a776e7a476b61215ec68c6511f3b8f1921d6e24
[up-head]: https://github.com/a2ui-project/a2ui/commit/36725eee042da90c526f469f94246f96e16fdc35
[spec-pin]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/docs/a2ui_protocol.md
[evo-pin]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/docs/evolution_guide.md
[evo-29]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/docs/evolution_guide.md#29-component-envelope-mixin-keys
[evo-22]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/docs/evolution_guide.md#22-standard-catalogs-basic
[sdks-pin]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/docs/sdks_spec.md
[cases-pin]: https://github.com/a2ui-project/a2ui/tree/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/test/cases
[a2a-pin]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/extensions/a2a/docs/a2ui_extension_specification.md
[wc-changelog]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/typescript/core/web_core/CHANGELOG.md
[react-changelog]: https://github.com/a2ui-project/a2ui/blob/7a776e7a476b61215ec68c6511f3b8f1921d6e24/typescript/renderers/react/CHANGELOG.md
[site-spec]: https://a2ui.org/specification/v1.0-a2ui/
[site-evo]: https://a2ui.org/specification/v1.0-evolution-guide/
[site-messages]: https://a2ui.org/concepts/messages/
[site-actions]: https://a2ui.org/concepts/actions-and-functions/
[site-sdks]: https://a2ui.org/concepts/sdks/#renderer-sdk
[site-versions]: https://a2ui.org/specification/versions.json
[site-roadmap]: https://a2ui.org/roadmap/
[pr-3603]: https://github.com/a2ui-project/a2ui/pull/3603
[pr-3665]: https://github.com/a2ui-project/a2ui/pull/3665
[pr-3726]: https://github.com/a2ui-project/a2ui/pull/3726
[pr-3735]: https://github.com/a2ui-project/a2ui/pull/3735
[pr-3799]: https://github.com/a2ui-project/a2ui/pull/3799
[pr-3820]: https://github.com/a2ui-project/a2ui/pull/3820
[pr-3850]: https://github.com/a2ui-project/a2ui/pull/3850
[pr-3854]: https://github.com/a2ui-project/a2ui/pull/3854
[pr-3868]: https://github.com/a2ui-project/a2ui/pull/3868
[pr-3999]: https://github.com/a2ui-project/a2ui/pull/3999
[pr-4008]: https://github.com/a2ui-project/a2ui/pull/4008
[pr-4025]: https://github.com/a2ui-project/a2ui/pull/4025
[pr-4028]: https://github.com/a2ui-project/a2ui/pull/4028
[pr-4044]: https://github.com/a2ui-project/a2ui/pull/4044
[pr-4078]: https://github.com/a2ui-project/a2ui/pull/4078
[pr-4093]: https://github.com/a2ui-project/a2ui/pull/4093
[pr-4181]: https://github.com/a2ui-project/a2ui/pull/4181
[pr-4336]: https://github.com/a2ui-project/a2ui/pull/4336
[pr-4373]: https://github.com/a2ui-project/a2ui/pull/4373
