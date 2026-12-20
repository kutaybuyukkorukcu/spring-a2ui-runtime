# Experiment: decision models at runtime choice points

**Status:** experiment on `experimental/decision-models`. Do not merge.
**Date:** 2026-12-20
**Never-merge.** This note records a measurement. It does not change compose, assemble, stream, fail-fast, or actions.

Decision models take a fixed set of options and return one pick with a probability. They cannot build a component tree. This experiment asked them only the runtime's real choice points:

1. assemble a registered spec, or fall back to dynamic compose
2. route a host-owned flow to its next step
3. a cheap yes/no action guardrail

The labeled cases are the showcase `mig-311` walkthrough: known brief, unknown intake, approval, outcome, and the host allow-list.

## What was checked

Official APIs, read 2026-12-20:

- OpenAI Decisions API, public beta 2026-10-06, generally available 2026-10-22. `POST /v1/decisions`, model `gpt-6-luna`. [Guide](https://developers.openai.com/api/docs/guides/decisions), [create](https://developers.openai.com/api/reference/resources/decisions/methods/create/). Uncached input $0.10 / 1M tokens; output tokens are not charged.
- Spring AI 2.1.0 in this reactor already ships `DecisionModel` and `OpenAiDecisionModel`. Live OpenAI calls in this experiment go through that client. Spring AI expects a base URL that already includes `/v1`.
- TypeSafe Jev, `POST https://api.typesafe.ai/v1/systemone`. [Quick start](https://docs.typesafe.ai/introduction/quickstart), [models](https://docs.typesafe.ai/models). Jev 1.16 standard rate $0.042 / 1M input tokens. No Java/Spring AI client is in this reactor, so the experiment uses plain HTTP.
- a2ui-project roadmap: [PR #4474](https://github.com/a2ui-project/a2ui/pull/4474) and [PR #4603](https://github.com/a2ui-project/a2ui/pull/4603) add experimental Python decision tracks. [A2UI decision-models guide](https://a2ui.org/guides/decision-models/) (read 2026-12-20) delegates surface/template/component choices, not tree generation.

Chat baseline for the same closed choice: `gpt-6-luna` Chat Completions. Standard short rates on 2026-12-20: $0.10 / 1M input, $0.50 / 1M output ([pricing](https://developers.openai.com/api/docs/pricing)). This model rejects `temperature: 0`; the planner ran at the provider default.

## Isolation

Code lives in `packages/a2ui-runtime-experimental-decisions`. The published starters and the showcase do not depend on it. Beans load only when a host adds the jar **and** sets `a2ui.experimental.decision-models.enabled=true`. Default runtime behavior is unchanged.

`mvn verify` stays keyless. Live calls need `OPENAI_API_KEY` (and `TYPESAFE_API_KEY` or `JEV_API_KEY` for Jev). `LiveComparisonTest` also needs `A2UI_DECISION_LIVE=true`, so a present key does not turn CI into a paid run.

## Decision rule, written before the run

Adopt a choice point only if the decision model matches every labeled host rule, repeats the same pick, and beats the chat planner on cost. Host Java on these labeled steps is already $0 and exact, so a match is still not a reason to replace host Java.

Noise: one discarded warmup, then 5 repeats × 16 cases. Latency is p50 of the 80 timed calls. Cost is published rate × tokens reported by the provider.

## Live numbers (OpenAI)

Measured 2026-12-20 on this cloud agent with `OPENAI_API_KEY` present. Command: `LiveComparison` with 5 repeats. Full report: the PR evidence.

| Path | Accuracy vs labeled host rule | Same pick on 5/5 repeats | p50 latency | Cost per call |
|------|-------------------------------:|-------------------------:|------------:|--------------:|
| Host Java | 16/16 (1.000) | 16/16 | 0.001 ms | $0 |
| OpenAI Decisions `gpt-6-luna` via Spring AI | 12/16 (0.750) | 16/16 (1.000) | 122.004 ms | $0.00001889 |
| Chat planner `gpt-6-luna` | 12/16 (0.750) | 15/16 (0.938) | 1084.702 ms | $0.00004201 |

By choice point, last of the 5 repeats:

| Choice point | Decisions API | Chat planner | Host Java |
|--------------|--------------:|-------------:|----------:|
| Assemble vs compose (6 cases) | 6/6 | 6/6 | 6/6 |
| Flow next step (5 cases) | 2/5 | 3/5 | 5/5 |
| Yes/no guardrail (5 cases) | 4/5 | 3/5 | 5/5 |

Misses on the last repeat:

- Decisions: `flow-capture-remaining` picked `assemble:case-brief` instead of `compose`; `flow-approve` picked `assemble:ops-approval` instead of `assemble:change-outcome`; `flow-unknown-action` picked `assemble:ops-approval` instead of `deny`; `guard-submit-empty` picked `allow` instead of `deny`.
- Chat planner: `flow-submit-change` picked `assemble:case-brief` instead of `assemble:ops-approval`; `flow-unknown-action` picked `assemble:change-outcome` instead of `deny`; `guard-submit-complete` and `guard-approve` picked `deny` instead of `allow`.

## What the numbers are measuring

- **Accuracy** is agreement with the labeled showcase rule, not a quality score of a composed tree. ADR 005 keeps evaluation out of the merge gate; this experiment is a one-off measurement.
- **Latency** includes network RTT from this agent to `api.openai.com`. Host Java is in-process. The ~9× gap between Decisions (122 ms) and chat (1085 ms) is the closed-choice call versus a token-generating chat completion, after one discarded warmup.
- **Cost** uses the rates above and the provider's token counts. Decisions charges input only. Chat also charges the short JSON completion, which is why a similar input rate still costs about 2.2× more per call.
- **Determinism** is whether 5 repeats returned the same pick. Decisions did. Chat, at default temperature, flipped on 1 of 16 cases.
- **Jev:** no `TYPESAFE_API_KEY` or `JEV_API_KEY` was present. No Jev latency, cost, accuracy, or determinism was measured.

The limiter on a speed claim is the provider round trip, not local JSON. Doubling local work would not close a 122 ms vs 0.001 ms gap against host Java.

## Recommendation

**Reject** putting a decision model on the labeled `mig-311` steps. Host Java already chooses assemble vs compose, the next flow step, and the allow-list at $0 with the right answer. A 75% pick rate would send the showcase down the wrong step.

**Reject** using a decision model to compose. It cannot emit a catalog tree. Dynamic compose stays `generateA2Ui` then `renderA2Ui` ([ADR 006](../adr/006-prompt-first-generation.md), [ADR 007](../adr/007-progressive-rendering.md)). Known trees stay host `assemble` ([ADR 002](../adr/002-in-product-surfaces.md)).

**Revisit** only for an unlabeled intent where the host cannot write the rule in Java, the option set is closed, and a wrong pick fails closed. Even then, measure that host's cases. Do not copy the a2ui-project Python cascade into this runtime on the strength of this run.

**Jev:** revisit when a TypeSafe key is available. Until then there is no Jev evidence.

This branch stays unmerged.
