# Walk the demo in a browser

The Vite demo is the user surface for the showcase walkthrough. On the keyless profile the compose step streams one fixed intake, so a browser can finish submit, approve, and reject with no provider key.

## Sub-features

- `browser-open` loads the workspace chrome, the `mig-311` record, and an empty ledger.
- `browser-brief` opens the assembled brief and shows **Capture remaining facts**.
- `browser-compose` streams the keyless intake with **Notes**, **Rollback window**, **Extra risk**, and **Submit for review**.
- `browser-approve` submits the filled intake and approves the pending change.
- `browser-reject` repeats compose and submit, then rejects.
- `browser-reset` clears the slot and leaves ledger rows in place.
- `browser-request-id` sends `X-A2UI-Request-Id` on stream and action posts.

## How to get to it (user POV)

- Open `http://127.0.0.1:3000`.
- Click the `mig-311` record, then **Capture remaining facts**.
- Fill the three fields, click **Submit for review**, then **Approve change** or **Reject**.
- **Reset** clears the slot. It does not clear the host ledger.

## Driving it with the browser

Preconditions:

- `launch`, `launch-fe`, and `doctor` succeed.
- Ledger is empty, or you recorded the current rows.
- Playwright is available to `drive-browser.mjs`, or a real browser is open on port 3000.

- **Scripted walkthrough.** Run `node .cursor/skills/verify-spring-a2ui/drive-browser.mjs`. It writes `01-open.png` through `08-reset.png` under `/tmp/verify-spring-a2ui/evidence/browser/` and prints `drive-browser: ok`.
- **Open.** Heading `payments-api workspace`. Record `mig-311` / `schema migration`. Slot `Select a record. This slot is the only region that speaks A2UI.` Ledger `No writes yet.`
- **Brief.** Caption `Layout was not generated.` Title `mig-311 · schema migration`. Button `Capture remaining facts`.
- **Compose.** Caption `Composed for this case from the catalog.` Visible `Keyless showcase`, `Notes`, `Rollback window`, `Extra risk`, `Submit for review`. No error banner.
- **Approve path.** Fill notes `Staging failed on retry_key unique constraint`, rollback `15-minute restore`, risk `Customer-facing unique-key failure`. Submit. Visible `Review production change`, `Approve change`, `Reject`, ledger `PENDING_APPROVAL`. Approve. Visible `Recorded in your ledger`, ledger `APPROVED`, rollback `15-minute restore`.
- **Reject path.** Reset, open, compose, fill notes `second run`, rollback `10 min`, risk `retry`, submit, reject. Visible `Write was not applied`, ledger `REJECTED`.
- **Reset.** Slot returns to `Select a record`. Ledger rows stay.
- **Request id.** Stream and action requests carry `X-A2UI-Request-Id`.

## Gotchas

- A text-only compose surface (`Keyless showcase` with no submit button) is a failed walkthrough, not a pass.
- Reset does not relaunch the host. Ledger rows from approve and reject remain.
- The demo talks to the host through the Vite proxy. Drive port 3000, not 5001, for this feature.
- `a2ui-agent-starter` has no control on this page.
- Blank stream content is an HTTP recipe (`stream-blank`), not a browser control.
