# Verification framework

**Status:** steps 1 to 8 are done (through the PR-body review-guide CI check). Step 9 is skipped (owner, 2026-12-05). Step 10 is done (keyless showcase profile). Step 11 is done (repo-local verification skill). Step 12 is done (stored model responses ported from PR #32 onto v1.0; no re-record). Design is confirmed in [ADR 005](../adr/005-verification-framework.md).
**Branch:** step 1 bases on `main`. Later steps stack as needed. Each step is its own PR.
**Backlog:** [Verification framework](../../BACKLOG.md#next--verification-framework)

## In

- The layers, merge gate, review guide, and risk tiers in ADR 005, built as small PRs.
- Each PR changes at most about 400 lines, excluding recorded fixture data.
- Each PR's body uses the ADR 005 review guide, starting with this one.

## Out

- An evaluation layer, an LLM-as-judge, or scored benchmarks (ADR 005 decision 1).
- Runtime behavior, wire, or public API changes. A layer that finds a product bug reports it, and the fix is a separate PR with its own guardrail.
- Mutation testing and coverage thresholds.
- Browser end-to-end tests against demo apps in the library suite.

## Constraints

- No new dependency without owner approval in that PR's "Decisions for the owner".
- `mvn verify` stays near its current time (35 to 50 seconds on a cloud agent). A layer that adds more than 30 seconds says so in its review guide.
- `mvp-demo-host` and `mvp-demo-fe` run only when the owner names them (`.cursor/rules/work-lanes.mdc`).
- Model lanes follow `.cursor/rules/work-lanes.mdc`. **Small** means mechanical work for `composer-2.5`. **Medium** means the implementer is still `composer-2.5`, and what to assert is settled on the design lane first. A tier 3 change is still implemented by `composer-2.5`. `claude-opus-5-5` does one cross-check review per stack. Design and planning stay on `grok-4.7-high`.
- Steps order by risk removed before parallel two-hop adds compose threads. Model lane follows `.cursor/rules/work-lanes.mdc`. CI minutes are free on this public repository.

## Order

Steps are ordered by risk removed first, then by how much model-assisted work the step needs. Step 1 bases on `main`, so it can merge without the open stack. Steps 2 to 12 stack on this design PR, because they test code that exists only on the `3.0.0` line.

### 1. Run CI on every pull request

Done in `.github/workflows/ci.yml`.

- **Goal:** every pull request gets a CI run, for any base branch. `ci.yml` under `pull_request` used to list `branches: [main]`, so a PR whose base was another feature branch could miss Actions (PR #48 noted this while stacked). PRs targeting `main` already ran CI (for example #47, #48, and #50, each with a successful `build (21)` check).
- **Files:** `.github/workflows/ci.yml`. The `branches` filter under `pull_request` is removed. The `mvn test` step is removed, because `mvn verify` runs the same tests again. A push to `main` still runs CI.
- **Acceptance:** the PR shows one CI run with one `mvn verify` pass and per-module test counts on the current `main` head. A PR based on another feature branch shows a CI check after the trigger change. Until then, evidence from a PR targeting `main` or a local `mvn verify` on the stack head remains valid.
- **Model:** small. **Cost risk:** low.

### 2. Add the merge-gate rule and the PR template

Done: `.cursor/rules/merge-gate.mdc`, `.github/pull_request_template.md`, and `CONTRIBUTING.md` PR / Spotless wording.

- **Goal:** every agent and every human PR uses the ADR 005 checklist and review guide.
- **Files:** `.cursor/rules/merge-gate.mdc` (`alwaysApply`: checklist, review-guide headings, how to pick a tier), `.github/pull_request_template.md`, `CONTRIBUTING.md` (point the PR section at the template, and correct "Formatting is enforced with Spotless", which is false today).
- **Acceptance:** the next agent PR has the review guide without being asked. `mvn spotless:check` behavior and the `CONTRIBUTING.md` sentence agree.
- **Model:** small. **Cost risk:** low.

### 3. Validate every emitted envelope against the vendored schema

Done: `A2UiEmittedEnvelopeAssert` in the web starter tests, adopted by the stream, action, and function ingress integration tests. `A2UiVendoredSchemaRefTest` resolves every `$ref` in the vendored schemas and in the basic catalog the showcase contribution targets.

- **Goal:** catch wire drift in what the runtime actually sends, not only in hand-built messages. Catch unresolvable `$ref`s like the PR #39 `DynamicString` finding.
- **Files:** a shared test assertion in the web starter test sources that parses SSE frames and `POST /a2ui/actions` bodies and validates each envelope against `META-INF/a2ui/v1/agent_to_renderer.json`. Adopt it in the stream, action, and function ingress integration tests. A core test that loads every vendored schema and the showcase catalog contribution and resolves each `$ref`.
- **Acceptance:** a probe that renames one serialized field fails the integration tests. A probe that adds a `$ref` to a missing `$defs` entry fails the `$ref` test. Both probes are reverted, and their failing output is in the PR body.
- **Model:** medium. **Cost risk:** low. It may find real wire bugs, which become separate PRs.

### 4. Check docs against the code

Done: `DocsAccuracyTest` in the showcase test sources. It reads `README.md`, `docs/guides/*.md` (migration guides excluded), and `docs/rest-api.md`. A backticked `A2Ui*` type must load, an error code must be held by `A2UiActionErrorCodes` and the other code holders, and a relative Markdown link must resolve. `CHANGELOG.md` and ADRs stay out of the scan.

- **Goal:** catch names, error codes, and versions in docs that do not exist in code. Five of the PR #39 findings were of this kind.
- **Files:** a JUnit test in the showcase test sources (it can load every library class). It reads `README.md`, `docs/guides/*.md`, and `docs/rest-api.md`. It fails on a backticked `A2Ui*` type that does not load, or on an error code missing from `A2UiActionErrorCodes` and the other code holders. Migration guides, `CHANGELOG.md`, and ADRs document removed names, so they are excluded or allow-listed by file and name. Relative Markdown links must point at files that exist.
- **Acceptance:** a probe that adds `A2UiUserAction` to `docs/guides/hosting-actions.md` fails the test. Drift the test finds on the current tree is fixed in the same PR when the fix is docs-only, or listed for the owner when it is not.
- **Model:** medium. **Cost risk:** low.

### 5. Generate outcome sequences against the ingress maps

Done: `A2UiIngressMapPropertyTest` in the web starter. jqwik 1.9.3 is test-scoped and pinned in the parent pom (owner approved 2026-12-05). Exhaustive outcomes plus generated sequences cover run, return, throw, join, waiter timeout, TTL expiry, and cap-full for `A2UiIngressDeduper` and `A2UiPendingRendererCalls`. Clocks and caps use the existing constructors.

- **Goal:** the dedupe and pending-call maps stay correct for every mix of outcomes, before parallel two-hop generation adds threads to compose.
- **Files:** web starter tests for `A2UiIngressDeduper` and `A2UiPendingRendererCalls`. Generated sequences of run, return, throw, join, waiter timeout, TTL expiry, and cap-full on one or a few keys. Properties: the work runs at most once per stored slot; no joined future stays incomplete after its owner returns or throws; a full map executes instead of rejecting; a replay returns the stored result.
- **Acceptance:** reintroducing the PR #39 blocker (no release of the slot when work throws) fails a generated case. The case count is capped so the tests add under 10 seconds.
- **Decision for the owner:** use jqwik (a new test-scoped dependency) or plain JUnit with a seeded `Random` (no dependency, weaker shrinking). **Approved 2026-12-05:** jqwik 1.9.3, test scope, version pinned in the parent pom.
- **Model:** medium. **Cost risk:** medium. Concurrency tests that flake cost reruns, so each case uses latches, not sleeps.

### 6. Trace ADR 004 rules to tests

Done: a rule-trace table under the testing strategy in ADR 004. `DocsAccuracyTest.adr004RuleTraceNamesExistingTests` fails when a named class or method is missing from `packages/**/src/test/java`. New library tests cover the idempotency and function-resolution rules that had no failing test (source component fingerprint, call or catalog mismatch, string `true` confirmation slot, request id not a dedupe key, assemble catalog resolution, `@index`, ingress caller codes).

Not rows yet, left for a follow-up: first-match `supports` when two handlers match, meter kinds `renderer_response` and `error`, the planner function block, recording `sendDataModel`, the host code `INVALID_USER_ACTION`, and the controller mapping of `ACTION_NOT_HANDLED` to HTTP 422 and `CONFIRMATION_REQUIRED` to HTTP 409.

A probe that uppercase `TRUE` stays unconfirmed failed. `isConfirmed` uses `equalsIgnoreCase`. `uppercaseTrueDoesNotOpenTheConfirmedSlot` is `@Disabled` so `mvn verify` stays green. The owner decides whether to tighten that check or amend the ADR 004 sentence that names the string `true`.

- **Goal:** each behavior rule in ADR 004 has a named test, so a missing rule is visible before review.
- **Files:** a rule-to-test table appended to ADR 004 under its testing strategy. Missing tests are added. The docs check from step 4 learns to confirm that each named test class and method exists.
- **Acceptance:** deleting one listed test method fails the docs check. Every idempotency and function-resolution rule in ADR 004 has a row.
- **Model:** medium. **Cost risk:** medium (reading ADR 004 against the tests is the expensive part).

### 7. Add ArchUnit rules for the library packages

Done: `RuntimeLibraryArchitectureRulesTest` beside `ArchitectureRulesTest` in the showcase test sources. Three rules over `com.kutaybuyukkorukcu.a2ui.runtime..`: core (non-starter packages) has no `org.springframework` dependency; `a2ui-runtime-spring-starter` does not depend on `webstarter`; web starter does not depend on showcase. Each rule’s `.because(...)` names where to put the dependency instead.

- **Goal:** the build rejects dependency mistakes in the runtime, not only in the showcase.
- **Files:** a second ArchUnit test class beside `apps/be-transform-showcase/.../architecture/ArchitectureRulesTest.java`, importing `com.kutaybuyukkorukcu.a2ui.runtime..`. Candidates, each confirmed against the code before it is added: core has no `org.springframework` dependency; the web starter does not depend on showcase classes. Each rule's failure message names the type to use instead (pstack `correct`).
- **Acceptance:** each rule is shown failing on a probe import, then the probe is reverted.
- **Model:** small. **Cost risk:** low.

### 8. Check the PR body in CI

Done: `review-guide` job in `.github/workflows/ci.yml` and `.github/scripts/check-pr-review-guide.sh`. Required headings are read from `.github/pull_request_template.md` (`^#{2,3} ` lines). The job runs on `pull_request` (`opened`, `synchronize`, `reopened`, `edited`); the body is passed as `PR_BODY` from `github.event.pull_request.body`.

- **Goal:** a PR without the review guide cannot pass CI.
- **Files:** a job in `.github/workflows/ci.yml` that reads the pull request body from the event payload and fails when a review-guide heading is missing. No new action or dependency.
- **Acceptance:** a draft PR without the headings fails the job. This PR's body passes it.
- **Timing:** after three PRs have used the template from step 2, so the headings have settled.
- **Model:** small. **Cost risk:** low.

### 9. Model the dedupe slots formally

**Skipped (owner, 2026-12-05).** No adopters yet; stay pragmatic. Step 5 property tests already catch the PR #39 bug class. Revisit only if a review of parallel two-hop generation flags ordering risk in `A2UiIngressDeduper`. No TLA+ model and no `.cursor/skills/verify-ingress-dedupe/`.

- **Goal:** check every order of claim, join, complete, abandon, timeout, and eviction for one key, within stated bounds.
- **Files:** `.cursor/skills/verify-ingress-dedupe/`, generated with pstack `create-formal-verification-skill`, with its model files, the coverage record (`A2UiIngressDeduper`, the `A2UiActionService` call sites), and the sync commit.
- **Acceptance:** the skill's own proof step: a scratch change that breaks the property in the real code is caught, then dropped. The run command and tool version are in the skill.
- **Decision for the owner:** declined (2026-12-05). No TLA+ tools. Step 5 already covers the orderings that matter until a review of parallel two-hop generation flags ordering risk in `A2UiIngressDeduper`.
- **Model:** medium to large. **Cost risk:** high. Building a model that is true to the code is the most model-heavy step in this plan. Skip it if step 5 already covers the orderings the owner cares about.

### 10. Add a keyless showcase profile

Done: non-default `keyless` profile in `apps/be-transform-showcase`. `ScriptedSurfaceChatModel` returns fixed `generateA2Ui` and `renderA2Ui` arguments for one surface. OpenAI auto-configuration is off on that profile, so no provider key is required and no provider is called. The default `dynamic` profile is unchanged.

- **Goal:** the showcase starts without a provider key, so an agent can drive it.
- **Files:** `apps/be-transform-showcase` only: a profile with a scripted `ChatModel` that returns fixed tool-call arguments. No library change.
- **Acceptance:** `mvn -pl apps/be-transform-showcase spring-boot:run` with that profile serves one surface on `/a2ui/surface/stream` with no key set.
- **Decision for the owner:** confirmed in ADR 005 item 9. The scripted model is the non-default `keyless` profile.
- **Model:** medium. **Cost risk:** low.

### 11. Generate the repo-local verification skill

Done: `.cursor/skills/verify-spring-a2ui/` with `SKILL.md`, `features/`, and `verify-spring-a2ui.sh`, generated with pstack `create-verification-skill`. The helper packages this checkout and starts the showcase jar on the non-default `keyless` profile at port 5001, with provider keys removed from that process. The map covers streaming a surface, posting an event with and without an idempotency key, calling an agent function, and fetching the basic catalog. Evidence is written under `/tmp/verify-spring-a2ui/evidence`. Cleanup does not delete it.

The showcase registers no agent function. `callAgentFunction` on this host returns an error envelope (`UNKNOWN_FUNCTION` or `INVALID_FUNCTION_CALL`). A response that carries `value` is an unmet precondition. No showcase production change in this step.

- **Goal:** a scripted way for any agent to launch the showcase, drive streams and actions, and capture evidence.
- **Files:** `.cursor/skills/verify-spring-a2ui/` with `SKILL.md` and `features/` (stream a surface, post an event with and without an idempotency key, call an agent function, fetch a catalog), generated with pstack `create-verification-skill`.
- **Acceptance:** the skill's own proof step: launch, doctor, drive one feature, capture evidence, clean up, and the evidence survives the cleanup.
- **Model:** medium. **Cost risk:** medium.

### 12. Replay stored model responses on the `3.0.0` line

Done: the PR #32 corpus replays through real `renderA2Ui`. `retry-then-valid` replays both stored payloads: the first fails validation and the second emits a surface. Every accepted payload also drives `POST /a2ui/surface/stream`. Emitted envelopes go through `A2UiEmittedEnvelopeAssert`. No provider key and no live call. The owner decided on 2026-12-05 to port the corpus to v1.0 rather than re-record. `ModelResponseRecorder` stays on PR #32. The planner retry loop itself stays covered by `A2UiDynamicToolsTest`, not by this corpus.

Kept, catalog id set to the v1.0 basic catalog, component trees left as the model sent them: `flat-adjacency`, `with-action`, `missing-prop`, `unknown-component`, `host-type-on-basic`, `empty-components`, `retry-then-valid`.

Dropped, because a faithful replay cannot keep the outcome the file name promises: `basic-card` and `stream-basic-card` (`Text.variant` `h3`), and `with-data` (`Text.variant` `h2` and `h4`). The v1.0 basic catalog allows only `caption` and `body`. Rewriting those values would change what the model sent. The stream test uses `flat-adjacency` in place of `stream-basic-card`.

- **Goal:** real provider output runs through the real compose path in CI, with no live call.
- **Files:** port PR #32 (`StoredModelResponseReplayTest`, `StoredModelResponseStreamIntegrationTest`, fixtures under `src/test/resources/model-responses/`) to v1.0, or record a new corpus.
- **Acceptance:** each fixture asserts the outcome its file name promises (for example `missing-prop` fails validation and `retry-then-valid` emits a surface), and the emitted envelopes pass the step 3 assertion.
- **Decision for the owner:** decided 2026-12-05. Port the PR #32 corpus to v1.0. Do not re-record. Drop a fixture that depends on a removed v0.9 catalog value.
- **Model:** medium. **Cost risk:** low for Cursor usage. No provider tokens.

### Later, gated

- **Spotless.** One mechanical PR runs `mvn spotless:apply` and binds `spotless:check` to `verify`, after conflicting open stacks clear. It exceeds the 400-line cap by nature. Or drop Spotless (ADR 005, confirmation 6).
- **Live prompt smoke.** A manual script that runs fixed intents against a live provider and prints the validation meters, for PRs that change `DynamicA2UiPromptProvider` or the `renderA2Ui` schema.
- **Portable user-level skill.** After three PRs have used the merge gate, copy the checklist, review guide, and tier table into a user-level skill for other repositories.
- **First maintenance passes.** `maintain-verification-skill` at the first release cut after step 11. Step 9 was skipped (owner, 2026-12-05), so there is no formal-model coverage record. Revisit `maintain-formal-verification-skill` only if a review of parallel two-hop generation flags ordering risk in `A2UiIngressDeduper`.

## Done

- [x] ADR 005 accepted by the owner
- [x] Step 1. CI on every pull request, one `mvn verify`
- [x] Step 2. Merge-gate rule and PR template
- [x] Step 3. Emitted-envelope conformance and schema `$ref` resolution
- [x] Step 4. Docs accuracy check
- [x] Step 5. Outcome sequences on the ingress maps
- [x] Step 6. ADR 004 rule trace
- [x] Step 7. ArchUnit rules for library packages
- [x] Step 8. PR-body review-guide CI check
- [x] Step 9. Formal dedupe model — skipped by the owner (2026-12-05)
- [x] Step 10. Keyless showcase profile
- [x] Step 11. Repo-local verification skill
- [x] Step 12. Stored model responses replayed on the `3.0.0` line
- [ ] Fold this plan into ADR 005 and delete it, per `.cursor/rules/docs-plans.mdc`
