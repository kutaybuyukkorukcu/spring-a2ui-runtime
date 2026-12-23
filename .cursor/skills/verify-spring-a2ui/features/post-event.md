# Post an event

Posting an event submits a change on the showcase ledger. The same body without an idempotency key is stored twice. The same body with the same `X-A2UI-Idempotency-Key` is stored once and the second response replays the first. The same key with a different body is rejected. The showcase drive has no authenticated principal, so those posts share the anonymous caller scope.

## Sub-features

- `event-no-key` posts `submit_change` twice with no idempotency key and records two ledger rows.
- `event-same-key` posts the same body twice with one idempotency key and records one ledger row.
- `event-key-mismatch` reuses that key with a different summary and is rejected. The ledger does not grow.

## How to get to it (user POV)

- `POST /a2ui/actions` with `Content-Type: application/json`.
- The body is `version` `1.0` and an `action` object. Optional sibling `metadata` may carry `a2uiRendererDataModel`. `surfaceId` is `main`. `name` is `submit_change`. `context` includes `service`, `changeType`, and `summary`.
- Send `X-A2UI-Idempotency-Key` only for the keyed sub-features. Send `X-A2UI-Request-Id` on every post so each attempt is identifiable. The request id is not a dedupe key.

## Driving it with curl

Preconditions:

- Doctor passes for `http://127.0.0.1:5001`.
- Record `GET /api/demo/info` ledger length before the first post in this feature. The recipes below assume that length is the baseline and that these summaries are not already stored.

- **Post twice with no key.** Use summary `Verify submit without a key`. The body is `{"version":"1.0","action":{"name":"submit_change","surfaceId":"main","sourceComponentId":"submit_btn","timestamp":"2026-05-19T00:00:00Z","context":{"service":"payments-api","changeType":"config","summary":"Verify submit without a key"}}}`. Run it twice:

  `curl -sS --max-time 90 -D /tmp/verify-spring-a2ui/evidence/post-event/nokey-1.headers -o /tmp/verify-spring-a2ui/evidence/post-event/nokey-1.json -X POST http://127.0.0.1:5001/a2ui/actions -H 'Content-Type: application/json' -H 'X-A2UI-Request-Id: verify-nokey-1' -d '<body>'`

  `curl -sS --max-time 90 -D /tmp/verify-spring-a2ui/evidence/post-event/nokey-2.headers -o /tmp/verify-spring-a2ui/evidence/post-event/nokey-2.json -X POST http://127.0.0.1:5001/a2ui/actions -H 'Content-Type: application/json' -H 'X-A2UI-Request-Id: verify-nokey-2' -d '<body>'`

  Both headers contain `200`. The two bodies contain different `changeId` values. Both contain `PENDING_APPROVAL` and `"nextStep":"approval"`.
- **Read the ledger.** Run `curl -sS --max-time 90 http://127.0.0.1:5001/api/demo/info -o /tmp/verify-spring-a2ui/evidence/post-event/ledger-after-nokey.json`. `.ledger` length is the baseline plus 2, and both change ids are present.
- **Post twice with one key.** Use a different summary, `Verify submit with a key`, and the same body shape. Header `X-A2UI-Idempotency-Key: verify-keyed-submit`. Request ids `verify-keyed-1` and `verify-keyed-2`. Save headers and bodies as `keyed-1.*` and `keyed-2.*` in the same evidence directory. Both responses are `200`. Both bodies contain the same `changeId`. The second body still contains `"requestId":"verify-keyed-1"` inside the action result, because the replay returns the stored messages. The second response header `X-A2UI-Request-Id` is `verify-keyed-2`.
- **Read the ledger again.** Save `ledger-after-keyed.json`. Length is the previous length plus 1. The new id equals the shared `changeId`.
- **Mismatch the key.** Keep `X-A2UI-Idempotency-Key: verify-keyed-submit` and change the summary to `Verify submit with a key, changed`. Request id `verify-keyed-mismatch`. Save `mismatch.headers` and `mismatch.json`. The status is `400`. The body `code` is `INVALID_CLIENT_EVENT` and `error` contains `Idempotency key was already used for a different event`.
- **Confirm the mismatch wrote nothing.** Save `ledger-after-mismatch.json`. Length equals `ledger-after-keyed.json`.

## Gotchas

- `surfaceId` must be `main`. Another surface id is HTTP 422 `ACTION_NOT_HANDLED`.
- Empty `context` is HTTP 400 `INVALID_USER_ACTION`. The recipe's three context fields are required.
- `timestamp` is not part of the idempotency fingerprint. Changing only the timestamp still replays. Changing `summary`, `service`, `changeType`, `name`, `surfaceId`, or `sourceComponentId` mismatches.
- The same `X-A2UI-Request-Id` with no idempotency key stores two rows. Do not treat that header as a key.
- The ledger is process-local. Cleanup drops it. A new launch starts empty.
- The approval surface also contains `"@path":"/changeId"`. The stored id is the `chg-` value in the action result and in `.ledger[].id`.
- A replay returns the first response body, including the first request id inside the action result. Compare `changeId` and the ledger, not the response header, to see that the second call did not store a new change.
- The response repeats `X-A2UI-Request-Id`. Read the value. Do not require the header to appear once.
