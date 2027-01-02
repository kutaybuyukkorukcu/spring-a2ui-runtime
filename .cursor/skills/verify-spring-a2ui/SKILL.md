---
name: verify-spring-a2ui
description: "Launch the spring-a2ui showcase on the keyless profile and drive its HTTP, SSE, and Vite demo (port 3000) to capture evidence. Use when an agent needs to prove showcase or demo behavior without a provider key or tokens."
---

# Verify spring-a2ui

Two surfaces:

- Showcase host HTTP and SSE on port 5001.
- Vite demo `apps/fe-a2ui-demo` on port 3000, which proxies `/a2ui` and `/api` to 5001.

Library tests stay on `mvn verify`. Browser proof uses the keyless profile: scripted compose, zero live model calls. `a2ui-agent-starter` is not on the showcase runtime classpath.

One process owns port 5001. One process owns port 3000. A second launch is refused while anything else is listening there. The ledger is in memory and starts empty on each showcase launch. Do not drive a process this skill did not start.

Provider keys are removed from the showcase launch environment. The `keyless` profile does not call a provider. Do not export `OPENAI_API_KEY` or `GROQ_API_KEY` for a drive.

## Launch

From the repository root, with JDK 21, `mvn`, `curl`, `jq`, `python3`, and (for the demo) `npm` on `PATH`:

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch-fe
```

The helper packages this checkout (`mvn -pl apps/be-transform-showcase -am package -DskipTests -B -ntp`) and starts the Spring Boot jar:

```bash
env -u OPENAI_API_KEY -u GROQ_API_KEY -u OPENAI_BASE_URL \
  java -jar apps/be-transform-showcase/target/a2ui-showcase-host-*.jar \
  --spring.profiles.active=keyless
```

`-am` is required because the library modules are part of this reactor and are not installed for a fresh tree. `spring-boot:run` on that same reactor would try to start the library modules, so the helper packages first and then starts the one showcase jar. Tests are skipped in that package step; `mvn verify` is the test gate, not launch.

`launch-fe` runs `npm ci` when `node_modules` is missing, then `npm run dev -- --host 127.0.0.1 --port 3000` in `apps/fe-a2ui-demo`. Start the showcase first so the Vite proxy has a host.

Ready means:

- Showcase log contains `Started A2UiShowcaseApplication`.
- `GET http://127.0.0.1:5001/health` returns `"status":"healthy"`.
- For a browser drive, `GET http://127.0.0.1:3000/` succeeds and `GET http://127.0.0.1:3000/api/demo/info` returns the workspace.

The helper waits up to 5 minutes for the showcase and 60 seconds for Vite, then stops the process it started and exits non-zero. A failed launch copies the log to `/tmp/verify-spring-a2ui/evidence/launch-failure.log` or `launch-fe-failure.log`.

The README command `mvn -pl apps/be-transform-showcase spring-boot:run -Dspring-boot.run.arguments="--spring.profiles.active=keyless"` is the same profile and the same port. Use the helper so the process is the one recorded for cleanup.

## Doctor

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh doctor
```

Doctor is read-only. It exits non-zero unless every line holds:

- The pid in `/tmp/verify-spring-a2ui/run/pid` is alive, and its command line contains `spring.profiles.active=keyless`.
- The log contains `The following 1 profile is active: "keyless"`.
- Port 5001 is listened on by that process tree and by nothing else.
- `GET /health` has `"status":"healthy"` and `"version"` equal to `<revision>` in the root `pom.xml` (today `4.0.0-SNAPSHOT`).
- `GET /api/demo/info` has `"productName":"payments-api workspace"` and `"generationMode":"dynamic"`.
- When `launch-fe` recorded a Vite pid, port 3000 is owned by that tree and `GET http://127.0.0.1:3000/api/demo/info` proxies the workspace.

`generationMode` is `dynamic` for the default profile too. The profile line and the command line are what show this process is keyless. Run doctor before the first drive, and again after a drive that fails in a way doctor can see.

## Drive

Base URL `http://127.0.0.1:5001`. Demo URL `http://127.0.0.1:3000`. Send JSON as `Content-Type: application/json`. Save response headers and the body under the evidence directory named in **Evidence**. Use `--max-time 90` on every `curl`. Kill a hung `curl` by its pid, not by name.

Stable routes:

| Route | Role |
|-------|------|
| `POST /a2ui/surface/stream` | SSE. `Accept: text/event-stream`. |
| `POST /a2ui/actions` | One renderer-to-agent envelope, optional sibling `metadata`. Optional `X-A2UI-Idempotency-Key`, optional `X-A2UI-Request-Id`. |
| `GET /a2ui/catalogs/basic` | Vendored basic catalog. |
| `GET /api/demo/info` | Host ledger. Use it to see whether a drive wrote a change. |
| `GET /api/demo/records/{id}/open` | Assembled brief for `mig-311`. |
| `GET /health` | Process health. Not a feature. |

Spring writes `event:` with no space after the colon (`event:createSurface`) and `data:` with a space (`data: [DONE]`). Lifecycle events (`runStarted`, `toolProgress`, `assistantText`, `runFinished`) may appear before the surface because `a2ui.web.stream.lifecycle-events` is true. A pass still requires the surface envelopes and `event:done`. A failure contains `event:error`.

The basic catalog id is `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`.

Keyless compose streams one fixed intake: text **Keyless showcase**, fields **Notes**, **Rollback window**, **Extra risk**, and **Submit for review**. The demo walkthrough is brief → compose → submit → approve or reject.

Recipes are in `features/`. Start from a fresh launch unless a recipe says otherwise. The ledger survives for the life of the process, so a later recipe sees rows an earlier recipe inserted.

Browser drive, after launch, launch-fe, and doctor:

```bash
# Playwright is not a repo dependency. Install it outside the tree if needed:
#   npm install --prefix /tmp/pw playwright && /tmp/pw/node_modules/.bin/playwright install chromium
node .cursor/skills/verify-spring-a2ui/drive-browser.mjs
```

The script writes screenshots under `/tmp/verify-spring-a2ui/evidence/browser/` and fails if compose has no submit control, if approve/reject do not update the ledger, or if stream/action requests omit `X-A2UI-Request-Id`. A headed browser or the VM browser may follow the same feature files when Playwright is unavailable.

Host-down error path: stop the showcase, reload `http://127.0.0.1:3000`, and read `features/browser-host-down.md`. Restart with `launch` before any later drive.

## Evidence

Write proof under `/tmp/verify-spring-a2ui/evidence/<feature-id>/`. Cleanup does not delete that directory.

Each proof includes the request, the response headers, the response body, and a second read of the side effect. For a stream, the side effect is `GET /api/demo/info` showing the ledger did not gain a row. For an event, the side effect is the ledger row (or its absence on a replay or a rejection). For a catalog fetch, the side effect is a second `GET` with the same `catalogId` and an unchanged ledger. For a browser walkthrough, the side effect is the visible ledger table plus screenshots of each step.

Capture the action and the resulting state. Do not use a test-only endpoint. The keyless profile is the showcase compose path with a fixed tool-call answer; it is not a mock of the HTTP API. After a stream, confirm the launch log shows the keyless profile and that this process had no provider key. A log line that only mentions the default OpenAI base URL from configuration is not an outbound call; an outbound call is an HTTP client exchange with a provider host.

## Cleanup

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh cleanup
```

This sends `SIGTERM`, then `SIGKILL`, to the showcase and Vite pids the helper recorded and to their descendants. It deletes `/tmp/verify-spring-a2ui/run` (pid files and logs). It does not delete `/tmp/verify-spring-a2ui/evidence`. It does not kill by process name, and it does nothing when no pid was recorded.

Run cleanup after a failed launch too, so a broken attempt does not keep the port. Copy any log excerpt you need into the evidence directory before cleanup.

## Helpers

`verify-spring-a2ui.sh` is the shell helper. `drive-browser.mjs` is the Playwright walkthrough. Run them from anywhere; the shell helper finds the repository from its own path.

```bash
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh launch-fe
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh doctor
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh paths
.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh cleanup
node .cursor/skills/verify-spring-a2ui/drive-browser.mjs
```

`paths` prints `url`, `fe`, `run`, `evidence`, `log`, `pidfile`, `feLog`, and `fePidfile`.

## Maintenance

When a pull request adds or removes an HTTP route or an SSE event name, or at a Maven Central release cut, run pstack `maintain-verification-skill` on this skill. That pass is the one named in [ADR 005](../../../docs/adr/005-verification-framework.md).
