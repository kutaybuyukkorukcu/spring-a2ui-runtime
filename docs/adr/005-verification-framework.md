# ADR 005: Verification framework and merge gate

| Status | Accepted |
|--------|----------|
| Date | 2026-11-02 |
| Deciders | spring-a2ui maintainers |
| Complements | [ADR 001](001-streaming-surface-generation.md) (fail-fast on the stream) · [ADR 002](002-in-product-surfaces.md) (host owns writes and design system) · [ADR 004](004-action-and-function-identity.md) (ingress identity, idempotency, test strategy) |

This ADR decides how a change proves it is safe to merge, and what the owner reads instead of the diff. It does not change runtime behavior, the wire, or any public API. The standing principle is **shift left**: catch a failure class in design and types first, then in build checks, then in review for what tests still miss. Fix rounds follow the same order (Fix by design in [`.cursor/rules/guardrails.mdc`](../../.cursor/rules/guardrails.mdc)). The framework **shipped on the `3.1.0` line** (PRs #59–#68). The repo-local verification skill is at `.cursor/skills/verify-spring-a2ui/` (keyless showcase). Stored model responses replay the ported PR #32 corpus on the v1.0 compose path (no re-record). Step 9 (formal TLA+ dedupe model) stays skipped (owner, 2026-12-05).

## Context

Merges rest on deterministic evidence and a consistent, scalable way to run any phased plan. Maintainers read behavior summaries in the PR review guide, not the diff line by line. Review effort stays proportional to risk. Today the evidence for "safe" is mostly `mvn verify` plus whatever the authoring agent writes in the PR body.

### What `mvn verify` already covers

`mvn verify -B -ntp` on the `3.1.0-SNAPSHOT` line runs **488** tests with **1** skipped (~two minutes on a cloud agent after a cold build).

| Module | Tests | Kinds of test |
|--------|------:|---------------|
| `a2ui-runtime-core` | 167 | Unit tests (JUnit 5, AssertJ). `A2UiV1ConformanceTest` validates the official v1.0 fixtures at pin `7a776e7a4` against the vendored schemas. `A2UiShippedExamplesRawV1SchemaTest` guards RAW shipped examples. |
| `a2ui-runtime-spring-starter` | 16 | Auto-configuration and policy unit tests. |
| `a2ui-runtime-spring-web-starter` | 264 | Spring integration tests over MockMvc with a Mockito `ChatModel` / `ChatClient` (`A2UiTestConfiguration`). Parallel two-hop, live lifecycle, stored model replay, ingress property tests, emitted-envelope schema checks, and provider wire tests (`ForcedToolChoiceWireTest`). `A2UiIngressIdempotencyTest` covers single-flight and waiter timeout (one `@Disabled` probe for ADR 004 `TRUE` confirmation). |

> **Superseded in part by [ADR 006](006-prompt-first-generation.md) (2026-12-11).** `ForcedToolChoiceWireTest` recorded named `tool_choice` bodies. That test is gone. Prompt-first coverage is the dynamic stream tests plus `A2UiCatalogRefSchemasTest` and `A2UiToolSchemaGeneratorTest`. The counts in this table are the `3.1.0` baseline, not the current suite.
| `a2ui-showcase-host` | 41 | `RuntimeSurfaceE2ETest` drives the showcase over MockMvc. `KeylessShowcaseProfileTest`, docs-accuracy, catalog few-shot schema test. ArchUnit rules on showcase and library packages. Library verification does not include demo-app browser tests. |

### What it missed

A large-model review of PR #39 found problems after `mvn verify` was green:

| Finding | Kind | Check that would have caught it |
|---------|------|---------------------------------|
| A thrown agent function left its dedupe slot in flight, so a retry waited on `join()` | Blocker | A concurrency test over every work outcome (return, throw), or a model of the slot states. PR #40 now makes the bad state hard to write (`runEvent` / `runFunction`). |
| The same idempotency key with a different event fingerprint; `functionCallId` dedupe across surfaces; a `rendererOnly` `@call` with no `catalogId` | Idempotency and function resolution | Tests derived one-to-one from the ADR 004 rules. The ADR listed the rules, and nothing checked that each rule had a test. |
| A host function args schema that `$ref`s `common_types.json#/$defs/DynamicString` did not resolve | Schema | A check that every `$ref` in vendored and contributed schemas resolves. |
| BACKLOG, README, migration guide, and upstream-issue wording that no longer matched the code or the upstream state | Docs accuracy | A check that names, codes, and versions in docs exist in code, and that upstream claims carry a date and a link. |

The repository has other gaps of the same kind:

- `.github/workflows/ci.yml` used to run on `pull_request` only when the base branch was `main` (see PRs #47, #48, #50). A PR whose base was another feature branch did not match that filter. Step 1 (shipped in **`3.1.0`**) removed the `branches` filter under `pull_request` and runs `mvn verify` once. A push to `main` still runs CI.
- CI used to run `mvn test` and then `mvn verify`. There is no Failsafe split, so the second step ran every test again. Step 1 leaves one `mvn verify`.
- `CONTRIBUTING.md` says "Formatting is enforced with Spotless." The Spotless plugin has no execution bound to a phase and CI does not call it. `mvn spotless:check` fails today on all 50 Java files in `a2ui-runtime-core`.
- `apps/fe-a2ui-demo` has an `eslint` script and no tests. CI builds it (`npm ci` and `npm run build`). Browser end-to-end stays off the merge gate.
- JaCoCo writes a report and enforces no threshold.
- There is no PR template. Each PR body has its own shape.

## Decision

### Verification gates merges; evaluation does not

**Verification** is a deterministic check with a pass or fail answer: the same input gives the same result, and a failure names the broken promise. Schema conformance, an HTTP status, a replayed stored result, and a dependency rule are verification.

**Evaluation** scores the quality of model output against a rubric. Examples are "did the composed surface fit the intent" and "did the planner pick sensible components". It needs a judge (a person or a model), and the same run can score differently twice.

The runtime's promise is verification-shaped. ADR 001 and ADR 002 promise catalog-bounded, validated, streamed, fail-fast surfaces in a product the host owns. Whether a surface is a good surface for that product depends on the host's catalog, prompt context, and model. The host owns that judgment.

Decisions:

1. Only verification gates a merge. No model-graded score blocks or allows a PR.
2. The runtime does not ship an evaluation layer. We do not add an LLM-as-judge, a quality rubric, or a scored benchmark.
3. Two places sit near evaluation, and both stay deterministic:
   - **Stored model responses.** Real provider tool-call arguments, recorded once and replayed in CI through the real `renderA2Ui` and assemble path. The model output is fixed, so the check is verification. The fixtures from PR #32 (open, v0.9.1 line) that still match the v1.0 basic catalog replay on the `3.0.0` line. Fixtures that depend on removed v0.9 catalog values were not ported. PR #32 was not re-recorded.
   - **Live prompt smoke.** The runtime does own prompt text (`DynamicA2UiPromptProvider`) and the `renderA2Ui` tool schema. Changes to those can move the share of model output that fails validation. When a PR changes them, the owner may run a fixed set of intents against a live provider and report counts from the existing meters (`a2ui.dynamic.validation.failed`, `a2ui.dynamic.validation.retry.success`, `a2ui.dynamic.validation.retry.failed`). These are counts, not scores. The run is manual, uses the owner's API key, and never gates CI.
4. We revisit the second decision only if the runtime starts to own content that decides surface quality beyond the planner prompt and the tool schema.

### Verification layers

Each layer has one question it answers. A layer is listed even when it does not exist yet, so a PR can say which layers it touched.

| Layer | Question it answers | Today | Target |
|-------|---------------------|-------|--------|
| Unit | Does this class keep its contract for concrete inputs? | 150 core tests and most starter tests | Unchanged. New tests follow pstack `principle-test-behavior-not-implementation`. |
| Contract and schema conformance | Is every envelope we emit, and every envelope we accept, valid against the vendored A2UI spec at its pinned commit? | Official fixtures and hand-built messages in `A2UiV1ConformanceTest`. Web starter integration tests validate each SSE envelope and each `POST /a2ui/actions` array element against `agent_to_renderer.json`, with `catalog.json` aliased to the basic catalog. A `callRendererFunction` for any other catalog is checked for that message's required keys. `A2UiVendoredSchemaRefTest` resolves every `$ref` in the vendored schemas and in the basic catalog the showcase contribution targets, using the spec runner's catalog `$ref` rules. | Every envelope that an integration test receives from `/a2ui/surface/stream` or `POST /a2ui/actions` is validated against `agent_to_renderer.json`. Every `$ref` in vendored and contributed catalog schemas resolves. |
| Decision traceability | Does each rule an ADR states have a test that would fail if the rule broke? | ADR 004 rule trace names one test per behavior rule, including every idempotency and function-resolution rule. `DocsAccuracyTest` fails when a named class or method is missing from library test sources. | New ADRs that state behavior rules list the test that covers each rule. The docs check confirms each named test exists. |
| Integration with mocked providers | Does the Spring wiring produce the right HTTP and SSE behavior when the model returns a known response? | MockMvc with a Mockito `ChatModel`; JDK `HttpServer` for provider wire bodies. Stored `renderA2Ui` arguments from the ported PR #32 corpus replay through `renderA2Ui`, and each accepted payload through `POST /a2ui/surface/stream`, inside `mvn verify`. No live provider. | Stored responses that still match v1.0 replay in CI. No live provider. |
| Concurrency and properties | Does shared state stay correct under every outcome and interleaving we can generate? | Hand-written single-flight and timeout tests, plus generated sequences in `A2UiIngressMapPropertyTest` (jqwik 1.9.3, test scope) for run, return, throw, join, waiter timeout, TTL expiry, and a full map on `A2UiIngressDeduper` and `A2UiPendingRendererCalls`. | Generated sequences of run, throw, join, timeout, and eviction against `A2UiIngressDeduper` and `A2UiPendingRendererCalls`. Shipped before parallel two-hop compose added a second compose thread. |
| Formal verification (optional) | Can any order of steps break the dedupe promise, within stated bounds? | Skipped (owner, 2026-12-05). No TLA+ model. Step 5 property tests cover the PR #39 slot-release bug class. | Revisit only if a review flags ordering risk between compose threads and `A2UiIngressDeduper`. |
| Guardrail lints | Does the build reject a pattern that caused a past bug? | Reflective deduper check; ArchUnit on showcase packages; `RuntimeLibraryArchitectureRulesTest` on core / starter / web-starter layering | Extend ArchUnit when a new dependency mistake class appears; each rule cites the bug or decision it encodes (per `.cursor/rules/guardrails.mdc`). |
| Docs accuracy | Do names, error codes, defaults, and versions in docs match the code? | `DocsAccuracyTest` in the showcase reads `README.md`, `docs/guides/*.md` (migration guides excluded), and `docs/rest-api.md`. It fails when a backticked `A2Ui*` type does not load, when an error code is missing from `A2UiErrorCode`, `A2UiActionErrorCodes`, `SurfaceErrorCodes`, and the other holders, or when a relative Markdown link does not resolve. `CHANGELOG.md` and ADRs are excluded from that scan. The ADR 004 rule trace is checked on its own: each named test class and method must exist under `packages/**/src/test/java`. | A JUnit test that reads Markdown and fails on a backticked `A2Ui*` type, or an error code, that does not exist in code. Upstream claims carry a date and a link. |
| Real browser end-to-end | Does a real renderer in a real browser render our surface and post an action the backend accepts? | Out of scope for the library suite | Not a CI gate. `mvn verify` covers library modules only. A cloud agent may record a manual demo proof when the owner names `mvp-demo-host` / `mvp-demo-fe` (`.cursor/rules/work-lanes.mdc`). |

### What runs where

Compute is CPU time on a laptop, a cloud agent VM, or GitHub Actions. Standard GitHub-hosted runners are free for public repositories, and this repository is public. A separate line item is model-assisted review: it scales with model size and how much of the diff and blast radius the review reads. The risk tiers below keep that effort proportional to change risk so the same rules work for every plan step.

| Layer | Owner laptop | Cloud agent | CI on every PR | Model-assisted review |
|-------|--------------|-------------|----------------|-------------|
| Unit, contract, decision traceability, integration, guardrail lints, docs accuracy | `mvn verify` | `mvn verify` before every push | Yes, one `mvn verify` | None to run. Writing them is small-model work. |
| Concurrency and properties | Inside `mvn verify` | Inside `mvn verify` | Yes. Generated cases are capped so `mvn verify` stays near today's time. | None to run. Writing them is medium-model work. |
| Formal verification | Skipped (owner, 2026-12-05) | Not run | Not in CI | None. No model to build. |
| Stored model responses | Inside `mvn verify` | Inside `mvn verify` | Yes | None in CI. Recording costs provider tokens once, on the owner's key. |
| Live prompt smoke | Owner's choice | Only with an owner-provided key | Never | Provider tokens on the owner's key. No Cursor model usage beyond starting the run. |
| Real browser end-to-end | Optional | Only when the owner names the demo apps | Never in CI | Small model for a scripted run; screen recording review costs more. |
| Model review of the PR | Never required | See the review policy below | Never | Scoped by risk tier. One `claude-opus-5-5` cross-check per tier 3 stack at most. |

### Merge gate checklist

A PR is ready for the owner when every line holds. The PR template and the merge-gate rule (see "What to create") carry this list.

1. **`mvn verify` is green on the PR head in CI**, not only on the author's machine. The PR body pastes `BUILD SUCCESS` and the test and skip counts per module, and explains any change in those counts.
2. **The PR body has a review guide** in the format below.
3. **Each durable correction names its guardrail**, per `.cursor/rules/guardrails.mdc`: the type or design change, the build-enforced check, or the `AGENTS.md` learned-rules line, in that order of preference. Proposed learned-rules and rule or skill edits belong under **Proposed guardrails** in the PR body.
4. **Each new test was seen failing before the fix.** The PR body pastes the failing output from the test run against the unfixed code, or from a probe that reintroduces the bug, as PR #40 did. A test that was never seen failing is not evidence.
5. **Docs match the code.** The docs-accuracy check passes. Any new claim about an upstream project (a release, an issue state, a renderer status) has a date and a link. A claim the author could not verify says so.
6. **The review that the risk tier calls for is done**, and each proven finding is fixed or deferred by the owner by name.
7. **Each decision listed for the owner has an answer.** An unanswered decision blocks the merge, even when CI is green.

### Review guide (required in every PR body)

The review guide is the part of the PR the owner reads. It replaces a line-by-line read for tier 0 and tier 1, and points a line-by-line read at the right files for tiers 2 and 3. It uses these headings, in this order:

```markdown
## Review guide

### Behavior changes
What a host, a renderer, or an operator can observe that is different after this PR.
One bullet per change, each written as "Before: ... After: ...". Say "None" for a docs-only or refactor PR.

### Decisions for the owner
Numbered questions with a recommended answer each. Only questions that change product
behavior, public API, wire format, dependencies, CI cost, or the docs' promises.
Say "None" when there are none.

### Read these files
Two or three files, each with one sentence on why it carries the risk.

### Evidence
- `mvn verify` result with per-module counts, and the count delta explained.
- The failing-before output for each new test.
- The guardrail for each fix.
- Anything run by hand (curl, browser recording) with the command or artifact.

### Not covered
What this PR does not prove, and which layer would.

### Risk tier
Tier 0 to 3, the reason, and the review that was done.
```

### Risk-tiered review policy

Review depth follows from the way of work: the same risk tiers and review guide apply to **any phased plan** in this repository, not only the verification framework. Deterministic gates carry most merges. Model-assisted review adds depth only where risk outruns what tests and lints already prove. Use a `claude-opus-5-5` cross-check when a change touches state that tests reach poorly, or when it changes a promise a host cannot easily work around. The PR #39 blocker was concurrency in the ingress path. The idempotency and schema findings were contract rules. None of them were in leaf logic.

PR #39 (A2UI v1.0 actions and functions: concurrency, idempotency, release cut) was the first tier 3 change in this repository. It received one large-model review before merge. That review found the dedupe-slot blocker and the contract and docs gaps that green `mvn verify` had missed.

| Tier | Changes in it | Review |
|------|---------------|--------|
| 0 | Docs, plans, comments, CI wording, formatting only | No model review. The docs-accuracy check and the review guide are enough. |
| 1 | Logic inside one class or module, behind existing tests, with no change to the wire, public API, schemas, or shared state | The authoring agent runs pstack `blast-radius` on a small model and puts the one safety fact in the review guide. No separate reviewer. |
| 2 | Public API, wire shape, error codes, HTTP status, vendored schemas, catalog validation, auto-configuration defaults, or docs that state those contracts | One review pass by a medium model, scoped to the files in "Read these files" and the ADR the PR implements. Findings count only when a run proves them. |
| 3 | Shared mutable state, concurrency, idempotency, retries, timeouts, caches (`A2UiIngressDeduper`, `A2UiPendingRendererCalls`, `A2UiActionService`, and compose threading once parallel two-hop lands), security-relevant input handling, or a release cut | One `claude-opus-5-5` cross-check with pstack `interrogate` or `blast-radius`, scoped to the diff and its blast radius. Only findings proven by a run survive. When a fix round follows, the next review reads only the new delta. |

The tier is the highest tier any changed file falls into. The authoring agent proposes it in the review guide, and the owner can raise it. A plan or review guide may raise the tier above this table; it must never lower it below the CI-enforced minimum (`.github/scripts/check-pr-risk-tier.sh` and `risk-tier-path-rules.sh`, keyed to the Tier 3 areas named in the table row above and compose-threading types such as `A2UiComposeExecutor`).

Review discipline (same for every plan step and every stack):

- Run at most one `claude-opus-5-5` cross-check per stack of PRs. Run it on the PR that carries the tier 3 change.
- Never re-review a whole stack after a fix. Review the fix commit.
- Do not run multi-model `arena` reviews on ordinary PRs. Keep them for a release cut, and only if the owner asks.
- Prefer deterministic checks that remove a whole class of finding over reviews that find one instance. The docs-accuracy test and the schema `$ref` test are examples.

### How the framework stays current

| What | When | How |
|------|------|-----|
| Repo-local verification skill and its feature map | At each Maven Central release cut, and when a PR adds or removes an HTTP route or SSE event name | Present at `.cursor/skills/verify-spring-a2ui/` (step 11). Keep it current with pstack `maintain-verification-skill`. Outcome is clean, changed, or blocked. A changed run ships one PR of corrections. |
| Formal model of the dedupe slots | Skipped (owner, 2026-12-05) | No coverage record. Revisit `maintain-formal-verification-skill` only if a review of parallel two-hop generation flags ordering risk in `A2UiIngressDeduper`. |
| Guardrail table in `AGENTS.md` | Durable lesson from a bug (`correct`), a reviewer finding, or an owner correction (`reflect` / `/learn`) | Same ladder in `.cursor/rules/guardrails.mdc`. Drop a rule once its mistake can no longer compile or pass the build. |
| This ADR's layer table | When a layer ships or is dropped | Edit the "Today" column in the same PR that changes it. |
| Performance claims (parallel two-hop is next) | Any PR that reports a speedup or a regression | pstack `benchmark-checklist` before the number goes in the PR body. |

### What to create

Repository-specific:

| Artifact | Path | Purpose |
|----------|------|---------|
| Merge-gate rule | `.cursor/rules/merge-gate.mdc` (`alwaysApply`) | Tells every agent the checklist, the review-guide headings, and how to pick a risk tier. |
| PR template | `.github/pull_request_template.md` | The review-guide headings, so a human-opened PR has the same shape. |
| CI trigger and steps | `.github/workflows/ci.yml` | Runs on every pull request, whatever its base. Runs one `mvn verify`. Later, a check that the PR body has the review-guide headings, and a path-filtered browser job. |
| Emitted-envelope conformance | Web starter test sources | A shared assertion that validates every envelope a test receives against the vendored `agent_to_renderer.json`, and a test that every schema `$ref` resolves. |
| Docs-accuracy test | Showcase test sources | Reads `README.md`, `docs/guides/`, and `docs/rest-api.md`. Fails on an unknown `A2Ui*` type or error code. Files that document removed names (migration guides, `CHANGELOG.md`, ADRs) are excluded or allow-listed by name. |
| Library ArchUnit rules | Showcase test sources, beside `ArchitectureRulesTest` | Rules over the runtime packages. Candidates to confirm against the code first: core has no Spring dependency; the web starter does not depend on the showcase. |
| Concurrency and property tests | Web starter test sources | Generated outcome sequences for the dedupe and pending-call maps. |
| Repo-local verification skill | `.cursor/skills/verify-spring-a2ui/` | Present (step 11). Generated with pstack `create-verification-skill`. Drives the keyless showcase over HTTP and SSE and records evidence that cleanup does not delete. |
| Formal verification skill | `.cursor/skills/verify-ingress-dedupe/` | Skipped (owner, 2026-12-05). Not created. |

Portable to other repositories as a user-level skill, once three PRs in this repository have used it:

- The verification-versus-evaluation rule.
- The merge gate checklist and the review-guide headings.
- The risk-tier table, with the tier 3 file list replaced by a per-repository list.
- The docs-accuracy method (backticked names must resolve; upstream claims need a date and a link). The scanner itself is repository-specific.

The repo-local skills, the ArchUnit rules, the conformance tests, and the CI file stay in this repository. Their content depends on this runtime's types, routes, and pinned spec.

## Alternatives rejected

**An LLM-as-judge evaluation suite in CI.** It costs model usage on every run, it can flip between runs on the same commit, and it scores something the host owns. A flaky gate trains everyone to rerun until green.

**A `claude-opus-5-5` cross-check on every PR.** Most PRs are tier 0 or tier 1, and review effort should track that distribution. A check that removes a class of finding still catches that class on the next PR.

**Rely on `mvn verify` alone.** PR #39 had 372 green tests when the review found the blocker, four contract findings, and five docs findings.

**Mutation testing (for example PIT) as a gate.** It answers "would a test notice this change" well, but each mutant reruns tests, which is costly with Spring contexts, and it needs a new plugin. The failing-before rule in the merge gate answers the same question for the tests a PR adds, at no compute cost. We may revisit mutation testing for `a2ui-runtime-core` only.

**A coverage threshold.** Line coverage says a line ran, not that an assertion would fail when it breaks. JaCoCo stays a report.

**Formal verification on every PR.** The model is useful when its covered files change. Running it otherwise spends time on a fixed answer.

**Browser end-to-end in the library test suite against demo apps.** ADR 004 already rejects `@a2ui/react/v0_9` against v1.0 envelopes as a passing client. Showcase and Vite sample apps are not in `mvn verify`.

## Consequences

- Every PR body gets longer by one section. The owner reads that section instead of the diff for tiers 0 and 1.
- CI runs on every pull request, whatever its base, and runs `mvn verify` once. A push to `main` still runs CI.
- The extra `mvn test` step is gone, so CI does not run the suite twice. No job depended on that step alone.
- New dependencies need owner approval. jqwik 1.9.3 is the approved property-testing library. A model checker such as TLA+ tools was declined with step 9 (owner, 2026-12-05). Approved tools are test-scoped or local, and none ships in a published module.
- The Spotless claim in `CONTRIBUTING.md` is false today. Either the claim changes, or one formatting PR reformats the code and binds `spotless:check` to `verify`. A mass reformat conflicts with every open PR, so it waits until the open stack merges.
- Prompt or tool-schema changes can still lower model output quality without failing any gate. The live prompt smoke is the owner's optional check for that.

## Confirmation

### Implementation record (`3.1.0`)

| Step | Outcome | PRs |
|------|---------|-----|
| 1. CI on every PR, one `mvn verify` | Done | (prior stack) |
| 2. Merge-gate rule + PR template | Done | #47 area |
| 3. Emitted envelope schema validation | Done | #59 |
| 4. Docs-accuracy | Done | #60 |
| 5. Ingress property tests (jqwik) | Done | #62 |
| 6. ADR 004 traceability | Done | #63 |
| 7. ArchUnit guardrails | Done | #64 |
| 8. Review-guide CI check | Done | #65; risk-tier floor added after PR #84 |
| 9. Formal dedupe model | Skipped | — |
| 10. Keyless showcase profile | Done | #66 |
| 11. Repo-local verification skill | Done | #67 |
| 12. Stored model responses on v1.0 | Done | #68 |

Confirmed by the maintainer (2026-11-29). These gate the implementation work above:

1. Only deterministic verification gates merges. The runtime ships no evaluation layer. The live prompt smoke is manual, optional, and reports meter counts only.
2. CI runs on every pull request, whatever its base, and runs `mvn verify` once (step 1).
3. The review guide is required in every PR body, and a CI check enforces its headings after the template has been used for a while.
4. The risk tiers and matching review depth scale with change risk for every plan step: no model review for tier 0, self-review for tier 1, one medium pass for tier 2, and at most one `claude-opus-5-5` cross-check per stack for tier 3 (precedent: PR #39 before merge).
5. The failing-before rule: each new test shows its failing output before the fix, in the PR body.
6. Spotless: fix the `CONTRIBUTING.md` claim now, and reformat plus enforce when no conflicting open stack remains. The other option is to drop Spotless.
7. New test-scoped dependencies or local tools, each approved in its own PR: jqwik 1.9.3 for property tests (approved 2026-12-05, pinned in the parent pom). TLA+ tools for the dedupe model were declined (owner, 2026-12-05): no adopters yet; step 5 property tests already catch the PR #39 bug class. Revisit only if a review of parallel two-hop generation flags ordering risk in `A2UiIngressDeduper`. No Playwright or other demo-browser driver in the library suite.
8. Stored model responses on the `3.0.0` line: the owner decided on 2026-12-05 to port the PR #32 corpus to v1.0 and not to re-record. Fixtures that depend on removed v0.9 catalog values stay out of the corpus.
9. The showcase gains a keyless profile with a scripted model, so the repo-local verification skill can drive it without an API key. This touches `apps/be-transform-showcase`, not a library module. Implemented as the non-default `keyless` profile.

## References

- [ADR 001](001-streaming-surface-generation.md), [ADR 002](002-in-product-surfaces.md), [ADR 004](004-action-and-function-identity.md)
- [BACKLOG](../../BACKLOG.md) — shipped verification framework on **`3.1.0`**
- `.cursor/rules/guardrails.mdc`, `.cursor/rules/work-lanes.mdc`, `AGENTS.md` (learned rules)
- pstack skills: `create-verification-skill`, `maintain-verification-skill`, `create-formal-verification-skill`, `maintain-formal-verification-skill`, `correct`, `blast-radius`, `interrogate`, `principle-prove-it-works`, `principle-test-behavior-not-implementation`, `benchmark-checklist`
