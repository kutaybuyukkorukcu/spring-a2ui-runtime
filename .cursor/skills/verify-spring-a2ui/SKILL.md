---
name: verify-spring-a2ui
description: "Launch the spring-a2ui showcase on the keyless profile and drive its HTTP and SSE surface (stream a surface, post an event, call an agent function, fetch the catalog) to capture evidence. Use when an agent needs to prove showcase behavior without a provider key or tokens."
---

# Verify spring-a2ui

The surface an agent can drive is the showcase host: HTTP and server-sent events on port 5001. The browser demo (`apps/fe-a2ui-demo`) is a separate app and is not part of this skill. Library tests stay on `mvn verify`.

One process owns port 5001. A second launch is refused while anything else is listening there. The ledger is in memory and starts empty on each launch. Do not drive a process this skill did not start.

Provider keys are removed from the launch environment. The `keyless` profile does not call a provider. Do not export `OPENAI_API_KEY` or `GROQ_API_KEY` for a drive.

## Launch

From the repository root, with JDK 21, `mvn`, `curl`, `jq`, and `python3` on `PATH`:

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch
```

The helper packages this checkout (`mvn -pl apps/be-transform-showcase -am package -DskipTests -B -ntp`) and starts the Spring Boot jar:

```bash
env -u OPENAI_API_KEY -u GROQ_API_KEY -u OPENAI_BASE_URL \
  java -jar apps/be-transform-showcase/target/a2ui-showcase-host-*.jar \
  --spring.profiles.active=keyless
```

`-am` is required because the library modules are part of this reactor and are not installed for a fresh tree. `spring-boot:run` on that same reactor would try to start the library modules, so the helper packages first and then starts the one showcase jar. Tests are skipped in that package step; `mvn verify` is the test gate, not launch.

Ready means both of these are true:

- The log contains `Started A2UiShowcaseApplication`.
- `GET http://127.0.0.1:5001/health` returns `"status":"healthy"`.

The helper waits up to 5 minutes, then stops the process it started and exits non-zero. A failed launch copies the log to `/tmp/verify-spring-a2ui/evidence/launch-failure.log`.

The README command `mvn -pl apps/be-transform-showcase spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=keyless"` is the same profile and the same port. Use the helper so the process is the one recorded for cleanup.

## Doctor

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh doctor
```

Doctor is read-only. It exits non-zero unless every line holds:

- The pid in `/tmp/verify-spring-a2ui/run/pid` is alive, and its command line contains `spring.profiles.active=keyless`.
- The log contains `The following 1 profile is active: "keyless"`.
- Port 5001 is listened on by that process tree and by nothing else.
- `GET /health` has `"status":"healthy"` and `"version"` equal to `<revision>` in the root `pom.xml` (today `3.1.0-SNAPSHOT`).
- `GET /api/demo/info` has `"productName":"payments-api workspace"` and `"generationMode":"dynamic"`.

`generationMode` is `dynamic` for the default profile too. The profile line and the command line are what show this process is keyless. Run doctor before the first drive, and again after a drive that fails in a way doctor can see.

## Drive

Base URL `http://127.0.0.1:5001`. Send JSON as `Content-Type: application/json`. Save response headers and the body under the evidence directory named in **Evidence**. Use `--max-time 90` on every `curl`. Kill a hung `curl` by its pid, not by name.

Stable routes:

| Route | Role |
|-------|------|
| `POST /a2ui/surface/stream` | SSE. `Accept: text/event-stream`. |
| `POST /a2ui/actions` | One renderer-to-agent envelope, optional sibling `metadata`. Optional `X-A2UI-Idempotency-Key`, optional `X-A2UI-Request-Id`. |
| `GET /a2ui/catalogs/basic` | Vendored basic catalog. |
| `GET /api/demo/info` | Host ledger. Use it to see whether a drive wrote a change. |
| `GET /health` | Process health. Not a feature. |

Spring writes SSE with no space after the colon: `event:createSurface` and `data:[DONE]`. Lifecycle events (`runStarted`, `toolProgress`, `assistantText`, `runFinished`) may appear before the surface because `a2ui.web.stream.lifecycle-events` is true. A pass still requires the surface envelopes and `event:done`. A failure contains `event:error`.

The basic catalog id is `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`.

Recipes are in `features/`. Start from a fresh launch unless a recipe says otherwise. The ledger survives for the life of the process, so a later recipe sees rows an earlier recipe inserted.

## Evidence

Write proof under `/tmp/verify-spring-a2ui/evidence/<feature-id>/`. Cleanup does not delete that directory.

Each proof includes the request, the response headers, the response body, and a second read of the side effect. For a stream, the side effect is `GET /api/demo/info` showing the ledger did not gain a row. For an event, the side effect is the ledger row (or its absence on a replay or a rejection). For a catalog fetch, the side effect is a second `GET` with the same `catalogId` and an unchanged ledger.

Capture the action and the resulting state. Do not use a test-only endpoint. The keyless profile is the showcase compose path with a fixed tool-call answer; it is not a mock of the HTTP API. After a stream, confirm the launch log shows the keyless profile and that this process had no provider key. A log line that only mentions the default OpenAI base URL from configuration is not an outbound call; an outbound call is an HTTP client exchange with a provider host.

## Cleanup

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh cleanup
```

This sends `SIGTERM`, then `SIGKILL`, to the pid the helper recorded and to its descendants. It deletes `/tmp/verify-spring-a2ui/run` (pid file and log). It does not delete `/tmp/verify-spring-a2ui/evidence`. It does not kill by process name, and it does nothing when no pid was recorded.

Run cleanup after a failed launch too, so a broken attempt does not keep the port. Copy any log excerpt you need into the evidence directory before cleanup.

## Helpers

`verify-spring-a2ui.sh` is the only helper. Run it from anywhere; it finds the repository from its own path.

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh doctor
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh paths
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh cleanup
```

`paths` prints `url`, `run`, `evidence`, `log`, and `pidfile`.

## Maintenance

When a pull request adds or removes an HTTP route or an SSE event name, or at a Maven Central release cut, run pstack `maintain-verification-skill` on this skill. That pass is the one named in [ADR 005](../../../docs/adr/005-verification-framework.md).
