# Native structured output

**Status:** spike, not shipped. Branch `cursor/native-structured-output-schema-5a73`. Base is `cursor/boot4-upgrade-pr1-b5a0` because PR #78 is not merged.

## In

- Offline checker in `a2ui-runtime-spring-web-starter` tests: OpenAI Structured Outputs strict mode (standard models) and Anthropic structured-output limits (2026-12-07 docs).
- Dump of the JSON Schemas dynamic compose sends today (`generateA2Ui`, `renderA2Ui` on basic v1.0 catalog) under `target/strict-schemas/`.
- Measured violation classes and size counts; no generation changes.

## Out

- Switching generation, removing forced tool choice, live model calls, success-rate measurement, token use.

## Done

- `OpenAiStrictSchemaChecker` + `OpenAiStrictSchemaComplianceTest` (library package tests only).
- This finding document.

## Constraints

- [ADR 001](../adr/001-streaming-surface-generation.md) phase 2 named shallow per-envelope structured output, not a catalog-wide DTO. Dynamic compose today sends the flattened `renderA2Ui` tool schema this spike measures. The spike does not change that ADR.
- [ADR 005](../adr/005-verification-framework.md): this check is verification (the same schema, the same rules, a pass or fail). It is not an evaluation of model output.
- No model calls. The library test does not depend on the showcase module. `ShowcaseCatalogContribution` was read to confirm it adds no component schemas.

## Rules checked

Sources (fetched 2026-12-07): [OpenAI Structured Outputs](https://platform.openai.com/docs/guides/structured-outputs) (developers.openai.com guide for `text.format` `json_schema` with `strict: true`), [Anthropic structured outputs](https://platform.claude.com/docs/en/build-with-claude/structured-outputs).

**OpenAI caps:** 5000 object properties total across all `properties` maps (including combinators and `$defs`, not double-counting through `$ref`); 10 levels of **object** nesting (root object = level 1; `anyOf` / `oneOf` / `allOf` / arrays do not add levels; nested objects add 1 to the nearest ancestor object depth); 1000 enum values total; 120000 characters in the sum of property names, `$defs`/`definitions` keys, string enum values, and string const values; for a single string enum with more than 250 values, combined enum string length ≤ 15000.

**Anthropic complexity:** optional parameters ≤ 24 per request (property names not listed on the enclosing object’s `required` array, counting nested `properties`); union parameters ≤ 16 (property schemas with `anyOf`, `oneOf`, or `type` as an array), also nested.

**Not documented on the OpenAI page:** a regex subset for `pattern`. The checker does not reject a `pattern` for OpenAI. `patternProperties` is absent from the supported-properties list, so the checker flags it as `unlistedKeyword` on standard strict. The fine-tuned section says those models **additionally** do not support `patternProperties` (and `minLength`, `maxLength`, `pattern`, `format`, `minimum`, `maximum`, `multipleOf`, `minItems`, `maxItems`). A keyword in that additional list still fails standard strict when it is also absent from the supported subset (`patternProperties`). `minimum` and `minItems` are in the supported subset, so they fail fine-tuned strict only.

Anthropic's supported regex list does not include Unicode properties (`\p{...}`), lookaround, backreferences, or word boundaries. The checker flags those in `pattern` and in `patternProperties` keys. Anthropic allows optional properties and documents a cap of 24; the checker counts them and does not also fail them as a missing `required` entry. OpenAI's rule is the opposite: every property must be listed in `required`, and an optional value is a union that includes `null`.

## Findings

### Showcase host catalog bytes

`ShowcaseCatalogContribution` (`apps/be-transform-showcase/.../ShowcaseCatalogContribution.java`) targets `BASIC_V1`, returns empty `componentSchemas()` and empty `functions()`, and adds few-shot `examplesText` only. The web-starter test builds the same contribution via `A2UiCatalogRegistry.withContributions` and asserts `renderA2Ui` input schema string is **identical** to basic v1.0.

### `generateA2Ui`

| Provider | Fits strict? |
|----------|----------------|
| OpenAI | **Yes** |
| Anthropic | **Yes** |

Schema: `A2UiDynamicTools.GENERATE_A2UI_INPUT_SCHEMA` — empty closed object.

```
OpenAI strict: true
Anthropic strict: true
Counts: objectDepth=1 propertyCount=0 enumCount=0 stringBudget=0 optionalParameters=0 unionParameters=0 oneOfCount=0 fineTunedKeywordHits=0
OpenAI violations (0):
Anthropic violations (0):
```

### `renderA2Ui` (basic v1.0 catalog)

| Provider | Fits strict? |
|----------|----------------|
| OpenAI | **No** |
| Anthropic | **No** |

Measured counts: `objectDepth=5`, `propertyCount=101`, `enumCount=104`, `stringBudget=1379`, `optionalParameters=63` (cap 24), `unionParameters=14` (cap 16), `oneOfCount=14`, `fineTunedKeywordHits=3` (`patternProperties`, `minItems`, `minimum`).

**OpenAI standard violations (128)** — by code (example pointer, count):

| Code | Example pointer | Count |
|------|-----------------|------:|
| `required` | `/properties/data` | 65 |
| `additionalProperties` | `/properties/components/items` (`true`; `data` is the same) | 26 |
| `oneOf` | `/properties/components/items/properties/text` | 14 |
| `unlistedKeyword` | root `$schema`; also `default` on `fit` and `patternProperties` on extensions | 13 |
| `externalRef` | `/properties/components/items/properties/name/oneOf/1/properties/svgPath` | 5 |
| `emptySchema` | `/properties/components/items/properties/weight` | 5 |

The 65 `required` hits are 63 properties absent from `required`, plus two objects that omit the `required` array: `@accessibility` and `@metadata`. OpenAI size caps (depth, properties, enums, string budget) are not exceeded.

Inlining is incomplete on the bytes the model receives:

- `weight` is `{}`. The catalog `$ref` is `#/$defs/Weight` (a number). The tool schema drops that `$ref` and does not substitute the target.
- `child`, `trigger`, and `content` keep a description only. Their `$ref` is `common_types.json#/$defs/Child`, which the inliner does not expand (it expands `ChildList`, not `Child`).
- Five nested `$ref`s remain as `common_types.json#/$defs/...` inside copied subschemas (Icon `name`, tab `title` and `child`, choice `label`). The guide's `$ref` examples are document-local (`#/$defs/...`). These targets are not in the tool schema.

**OpenAI fine-tuned extra keywords present (3):** `patternProperties` on extensions, `minItems` 1 on `tabs`, `minimum` 1 on slider `steps`. `minItems` and `minimum` are supported on standard strict, so they do not fail that verdict. `patternProperties` does, because it is not in the supported subset (it is also on the fine-tuned list).

**Anthropic violations (55)** — by code (example pointer, count):

| Code | Example pointer | Count |
|------|-----------------|------:|
| `additionalProperties` | `/properties/components/items` | 26 |
| `oneOf` | `/properties/components/items/properties/text` | 14 |
| `emptySchema` | `/properties/components/items/properties/weight` | 5 |
| `externalRef` | `/properties/components/items/properties/name/oneOf/1/properties/svgPath` | 5 |
| `unlistedKeyword` | root `$schema` | 1 |
| `patternProperties` | `/properties/components/items/properties/@metadata/properties/extensions` | 1 |
| `anthropicRegex` | that extensions pattern (`\p{XID_Start}` / `\p{XID_Continue}`) | 1 |
| `numericConstraint` | `/properties/components/items/properties/steps` (`minimum`) | 1 |
| `anthropicOptionalCap` | 63 optional parameters against the cap of 24 | 1 |

`minItems` 1 on `tabs` is inside Anthropic's allowed values (0 or 1). Union parameters are 14, under the cap of 16, so there is no `anthropicUnionCap` hit. Anthropic allows `default`; those eleven keywords are OpenAI `unlistedKeyword` hits only. Anthropic does not require every property to be in `required`.

The OpenAI size caps have room. The schema still does not fit either provider, because of keyword and shape rules. Anthropic's optional-parameter cap is already over. The union cap has two slots left.

## Transformation

Before Spring AI 2.1 `outputSchema` / OpenAI `text.format` `json_schema` with `strict: true` can accept the render schema, the generator has to change the bytes. `generateA2Ui` is already a closed empty object and fits both providers.

1. **Finish inlining.** Substitute `#/$defs/Weight` with its number schema. Treat `Child` as a string component id (the inliner already does that for `ComponentId`). Walk `$ref` inside copied `oneOf` and `items` nodes, and replace each `common_types.json#/...` ref with a document-local schema. Until that happens, `weight` is an empty schema and five refs point outside the document the model receives.

2. **Closed objects.** Every object needs `additionalProperties: false`. The open maps are `data`, function-call `args`, action `event.context`, and the extensions `patternProperties` map (whose pattern uses `\p{XID_Start}`, outside Anthropic's documented regex subset). A strict shape for those maps is an array of `{key, value}` objects.

3. **`oneOf` becomes `anyOf`.** Fourteen sites. Each arm has to be a strict object or a supported scalar. OpenAI's supported union is `anyOf`. Anthropic rejects `oneOf` by name.

4. **Optionals.** OpenAI requires every property to be listed in `required`. A value the model may omit is a union that includes `null` (`type: ["string", "null"]` or `anyOf` with `{"type": "null"}`). Doing that to today's 63 optional properties turns most of them into union parameters. Anthropic's union cap is 16, and the schema already has 14. The flat sibling object cannot be both OpenAI-strict and under Anthropic's 16-union cap. Anthropic also caps optional parameters at 24; 63 is already over, so leaving them optional fails Anthropic too.

5. **Per-component arm instead of one flat item.** The generator merges every catalog component's properties onto one object (101 properties, object depth 5). A strict shape is `anyOf` of one closed object per catalog type, with only that type's properties. Depth 5 against a cap of 10, and 101 properties against 5000, leave room for that split on the OpenAI size caps. The Anthropic union and optional caps still apply to the properties inside the arms, and Anthropic's unpublished grammar limit can reject a large `anyOf` even when the explicit caps pass.

6. **Drop keywords the subset does not list.** Remove root `$schema`. Remove `default` for OpenAI (Anthropic allows it). Keep `minItems: 1` and `minimum` only if fine-tuned OpenAI models are out of scope; Anthropic rejects `minimum`.

7. **Per-catalog budget the generator should enforce before a catalog is registered.** Measured on basic v1.0, which is also the showcase host catalog: 101 properties (cap 5000), object depth 5 (cap 10), 104 enum values (cap 1000), string budget 1379 (cap 120000), 14 union parameters (cap 16), 63 optional parameters (cap 24). The budget that bites is not the OpenAI size caps. It is the shape rules above, plus Anthropic's 24 optional and 16 union caps. A host catalog that adds component types spends the two remaining union slots immediately if those types add another `oneOf` property.

This spike gates the move. It does not switch generation or remove forced tool choice.