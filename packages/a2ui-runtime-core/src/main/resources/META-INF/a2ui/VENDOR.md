# Vendored A2UI schemas

A2UI v1.0 (current/stable per a2ui.org versions.json), as shipped in @a2ui/web_core / @a2ui/react 0.16.1, built from upstream commit 7a776e7a4.

Checked on 2026-11-28:

- [versions.json](https://a2ui.org/specification/versions.json) marks `"v1.0": "current"`.
- npm `latest` for `@a2ui/web_core` and `@a2ui/react` is still 0.16.1, published 2026-11-23 from [7a776e7a476b61215ec68c6511f3b8f1921d6e24](https://github.com/a2ui-project/a2ui/commit/7a776e7a476b61215ec68c6511f3b8f1921d6e24) (`chore(release): bump npm package versions for release`).
- The v1.0 JSON schemas at that commit (`common_types.json`, `agent_to_renderer.json`, `renderer_to_agent.json`, `catalog_definition.json`, `renderer_capabilities.json`, `renderer_data_model.json`, `catalogs/basic/v1/catalog.json`) match upstream `main` by canonical JSON. `specification/v1_0/json/*` and `specification/versions.json` are blob-identical with `main`.
- Prose in `specification/v1_0/docs/a2ui_protocol.md` and `a2ui_custom_functions.md` differs on `main` after that release (upstream #4336, 2026-11-24). Those files are Unreleased in the web_core changelog and are not part of 0.16.1. The pin stays at the release commit.

`renderer_capabilities.json` was vendored from that same pin on 2026-12-20 ([raw file](https://raw.githubusercontent.com/a2ui-project/a2ui/7a776e7a476b61215ec68c6511f3b8f1921d6e24/specification/v1_0/json/renderer_capabilities.json)).

`v1/PIN` is the full commit hash and nothing else. Do not invent catalog shapes — update by re-vendoring from that pin.
