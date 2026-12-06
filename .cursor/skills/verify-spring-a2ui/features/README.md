# spring-a2ui verification map

This directory is the maintained source for driving the showcase host over HTTP and SSE. Read this index, then use the matching feature file.

## Baseline preconditions

- Launch with `.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch` so the process is the keyless profile on `http://127.0.0.1:5001`.
- Run `verify-spring-a2ui.sh doctor` and require a passing doctor before the first drive.
- The ledger in `GET /api/demo/info` starts empty. Later features in one process see rows that earlier features inserted.
- Provider keys are unset in the showcase process. Do not point a drive at a default-profile process.
- Never drive an instance this verification run did not start. Port 5001 cannot host two showcases.

## Driving conventions

- Start every recipe from the baseline unless its preconditions say otherwise.
- Treat every command as literal. Keep headers, catalog ids, and JSON bodies unchanged.
- Drive with `curl` against `http://127.0.0.1:5001`. Use `--max-time 90`.
- Save headers, body, and the follow-up read under `/tmp/verify-spring-a2ui/evidence/<feature-id>/`.
- Do not delete that evidence directory during cleanup.

## Proof and skip reporting

- Capture the request and the resulting state, not only the final body.
- A stream proof includes the SSE body and a ledger read that shows no new change row.
- An event proof includes both responses and a ledger read.
- A catalog proof includes the `catalogId` and a second fetch.
- Record the feature id with every artifact.
- Report an unreachable path with the command you ran and the unmet precondition.
- Do not report a skipped entry point as verified through a different path.

## Feature entry contract

Each feature file starts with an H1 and one paragraph. It then uses four H2 sections, in order: `Sub-features`, `How to get to it (user POV)`, `Driving it with curl`, `Gotchas`.

## Features

- [Stream a surface](./stream-surface.md) posts `POST /a2ui/surface/stream` and reads one fixed keyless surface. With lifecycle events enabled, `toolProgress` (and related run events) may appear before surface envelopes; proof still requires the v1.0 surface sequence and `event:done`.
- [Post an event](./post-event.md) posts `submit_change` with no idempotency key, with a repeated key, and with a key that does not match the body.
- [Call an agent function](./call-agent-function.md) posts `callAgentFunction`. This host has no agent function, so the observable result is an error envelope.
- [Fetch a catalog](./fetch-catalog.md) reads `GET /a2ui/catalogs/basic`.
