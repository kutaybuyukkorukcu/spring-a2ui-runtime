# Fetch a catalog

Fetching a catalog reads the vendored basic catalog the showcase serves to a renderer. The document is static. A fetch does not write the ledger.

## Sub-features

- `catalog-basic` returns the basic catalog document.
- `catalog-repeat` returns the same catalog id on a second fetch.

## How to get to it (user POV)

- `GET /a2ui/catalogs/basic` with `Accept: application/json`.
- There is no other catalog route on this host.

## Driving it with curl

Preconditions:

- Doctor passes for `http://127.0.0.1:5001`.
- Record the ledger length from `GET /api/demo/info` before the fetch.

- **Fetch.** Run `curl -sS --max-time 90 -D /tmp/verify-spring-a2ui/evidence/fetch-catalog/headers.txt -o /tmp/verify-spring-a2ui/evidence/fetch-catalog/catalog.json -H 'Accept: application/json' http://127.0.0.1:5001/a2ui/catalogs/basic`. Status `200`. Content type is JSON. `jq -r .catalogId` prints `https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json`. `jq -e '.components.Text and .components.Button'` succeeds.
- **Fetch again.** Run `curl -sS --max-time 90 -o /tmp/verify-spring-a2ui/evidence/fetch-catalog/catalog-again.json http://127.0.0.1:5001/a2ui/catalogs/basic`. `.catalogId` matches the first file.
- **Confirm no ledger write.** Run `curl -sS --max-time 90 http://127.0.0.1:5001/api/demo/info -o /tmp/verify-spring-a2ui/evidence/fetch-catalog/ledger-after.json`. `.ledger` length equals the baseline.

## Gotchas

- The body is the full catalog schema. Keep it in the evidence file. A proof quotes `catalogId` and the component names; it does not need to paste the schema into a pull request.
- This route serves the bootstrap catalog. It does not list host-contributed examples. The showcase contribution adds example text for compose; it does not add a second HTTP catalog.
- A missing catalog id inside the file is a failed fetch even when the status is 200. Read `.catalogId`.
