# See the host-down error

When the showcase is not listening, the Vite demo still renders. Demo metadata fails, the record list is empty, and the page asks the operator to start the host on port 5001.

## Sub-features

- `browser-host-down` reloads the demo with port 5001 closed and shows the metadata warning.

## How to get to it (user POV)

- Stop the showcase.
- Open or reload `http://127.0.0.1:3000`.

## Driving it with the browser

Preconditions:

- Vite is still serving port 3000.
- Nothing is listening on port 5001. Use `cleanup` only when this skill started the showcase; otherwise stop the recorded showcase pid.

- **Stop the host.** Run `.cursor/skills/verify-spring-a2ui/verify-spring-a2ui.sh cleanup` if this run started both processes, then `launch-fe` again if cleanup also stopped Vite. Confirm `curl -sS --max-time 2 http://127.0.0.1:5001/health` fails.
- **Reload the demo.** Open `http://127.0.0.1:3000`. Save a screenshot to `/tmp/verify-spring-a2ui/evidence/browser-host-down/warning.png`. Visible text includes `Demo metadata unavailable` and `Start the showcase host on port 5001.` The records list has no `mig-311` button. The page does not crash.
- **Restore.** Run `launch` and `doctor` before any later recipe.

## Gotchas

- Vite proxies a down host as HTTP 500. The warning includes `Failed to load demo info: 500`.
- This path does not prove stream or action errors. Those need a live host.
- Restart the showcase after this recipe. Later features need port 5001.
