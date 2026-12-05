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
- `mvn verify -B -ntp` result with per-module counts, and the count delta explained.
- The failing-before output for each new test.
- The guardrail for each fix.
- Anything run by hand (curl, browser recording) with the command or artifact.

### Not covered
What this PR does not prove, and which [verification layer](docs/adr/005-verification-framework.md#verification-layers) would.

### Risk tier
Tier 0 to 3, the reason, and the review that was done.

**How to pick a tier** (highest tier among changed files; owner may raise):

| Tier | Examples | Review |
|------|----------|--------|
| 0 | Docs, plans, comments, CI wording, formatting only | No model review |
| 1 | Logic in one class or module behind existing tests; no wire, API, schema, or shared-state change | pstack `blast-radius` on a small model; one safety fact in this guide |
| 2 | Public API, wire, error codes, HTTP status, vendored schemas, catalog validation, auto-config defaults, contract docs | One medium-model pass on **Read these files** and the relevant ADR |
| 3 | Concurrency, idempotency, ingress maps, caches, security-sensitive input, release cut | One `claude-opus-5-5` cross-check per stack (pstack `interrogate` or `blast-radius`) |

Full policy: [ADR 005](docs/adr/005-verification-framework.md#risk-tiered-review-policy). Merge gate checklist: `.cursor/rules/merge-gate.mdc`.