# spring-a2ui verification map

This directory is the maintained source for driving the showcase host over HTTP and SSE, and the Vite demo in a browser. Read this index, then use the matching feature file.

## Baseline preconditions

- Launch with `.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch` so the process is the keyless profile on `http://127.0.0.1:5001`.
- For a browser recipe, also run `verify-spring-a2ui.sh launch-fe` so the demo is on `http://127.0.0.1:3000`.
- Run `verify-spring-a2ui.sh doctor` and require a passing doctor before the first drive.
- The ledger in `GET /api/demo/info` starts empty. Later features in one process see rows that earlier features inserted.
- Provider keys are unset in the showcase process. Do not point a drive at a default-profile process.
- Never drive an instance this verification run did not start. Port 5001 cannot host two showcases. Port 3000 cannot host two Vite demos.
- `a2ui-agent-starter` is not wired into the showcase runtime. There is no agent-starter UI flow.

## Driving conventions

- Start every recipe from the baseline unless its preconditions say otherwise.
- Treat every command as literal. Keep headers, catalog ids, and JSON bodies unchanged.
- Drive HTTP with `curl` against `http://127.0.0.1:5001`. Use `--max-time 90`.
- Drive the demo with `node .cursor/skills/verify-spring-a2ui/drive-browser.mjs`, or with a real browser using the same visible strings.
- Save headers, body, screenshots, and the follow-up read under `/tmp/verify-spring-a2ui/evidence/<feature-id>/`.
- Do not delete that evidence directory during cleanup.

## Proof and skip reporting

- Capture the request and the resulting state, not only the final body.
- A stream proof includes the SSE body and a ledger read that shows no new change row.
- An event proof includes both responses and a ledger read.
- A catalog proof includes the `catalogId` and a second fetch.
- A browser proof includes screenshots of each step and the ledger table after a write.
- Record the feature id with every artifact.
- Report an unreachable path with the command you ran and the unmet precondition.
- Do not report a skipped entry point as verified through a different path.

## Feature entry contract

Each feature file starts with an H1 and one paragraph. It then uses four H2 sections, in order: `Sub-features`, `How to get to it (user POV)`, `Driving it with curl` or `Driving it with the browser`, `Gotchas`.

## Features

- [Stream a surface](./stream-surface.md) posts `POST /a2ui/surface/stream` and reads one fixed keyless intake. With lifecycle events enabled, `toolProgress` (and related run events) may appear before surface envelopes; proof still requires the v1.0 surface sequence and `event:done`.
- [Post an event](./post-event.md) posts `submit_change` with no idempotency key, with a repeated key, and with a key that does not match the body.
- [Call an agent function](./call-agent-function.md) posts `callAgentFunction`. This host has no agent function, so the observable result is an error envelope.
- [Fetch a catalog](./fetch-catalog.md) reads `GET /a2ui/catalogs/basic`.
- [Walk the demo in a browser](./browser-walkthrough.md) opens `mig-311`, composes the keyless intake, submits, approves, then repeats through reject.
- [See the host-down error](./browser-host-down.md) reloads the demo while port 5001 is down and reads the metadata warning.
