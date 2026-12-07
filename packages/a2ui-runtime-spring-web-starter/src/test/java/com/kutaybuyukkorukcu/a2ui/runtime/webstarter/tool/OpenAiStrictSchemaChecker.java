package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Offline checker for JSON Schemas against OpenAI Structured Outputs strict mode (standard models,
 * not fine-tuned-only constraints) and Anthropic documented structured-output limits.
 *
 * <p><b>Object nesting depth (OpenAI cap: 10).</b> Only {@code object} nodes count. The root
 * object is depth 1. {@code anyOf}, {@code oneOf}, {@code allOf}, and array nodes do not add a
 * level. A nested object ({@code type} {@code object}, {@code type} array containing {@code
 * object}, or a node with {@code properties}) has depth 1 + the depth of its nearest ancestor
 * object.
 *
 * <p>OpenAI strict requires every property to appear in {@code required}. Anthropic structured
 * outputs allow optional properties and cap them at 24 per request, so a missing {@code required}
 * entry is an Anthropic optional-parameter count, not a required-list violation.
 */
final class OpenAiStrictSchemaChecker {

    private static final int OPENAI_MAX_DEPTH = 10;
    private static final int OPENAI_MAX_PROPERTIES = 5000;
    private static final int OPENAI_MAX_ENUM_VALUES = 1000;
    private static final int OPENAI_MAX_STRING_BUDGET = 120_000;
    private static final int OPENAI_LARGE_ENUM_THRESHOLD = 250;
    private static final int OPENAI_LARGE_ENUM_MAX_STRING_LEN = 15_000;

    private static final int ANTHROPIC_MAX_OPTIONAL_PARAMS = 24;
    private static final int ANTHROPIC_MAX_UNION_PARAMS = 16;

    private static final Set<String> OPENAI_ALLOWED_KEYWORDS = Set.of(
            "type",
            "properties",
            "items",
            "required",
            "additionalProperties",
            "description",
            "enum",
            "const",
            "anyOf",
            "pattern",
            "format",
            "multipleOf",
            "maximum",
            "exclusiveMaximum",
            "minimum",
            "exclusiveMinimum",
            "minItems",
            "maxItems",
            "$ref",
            "$defs",
            "definitions");

    private static final Set<String> OPENAI_UNSUPPORTED_COMPOSITION = Set.of(
            "allOf", "not", "dependentRequired", "dependentSchemas", "if", "then", "else");

    private static final Set<String> OPENAI_FINE_TUNED_ONLY = Set.of(
            "minLength",
            "maxLength",
            "pattern",
            "format",
            "minimum",
            "maximum",
            "multipleOf",
            "patternProperties",
            "minItems",
            "maxItems");

    private static final Set<String> ANTHROPIC_ALLOWED_KEYWORDS = Set.of(
            "type",
            "properties",
            "items",
            "required",
            "additionalProperties",
            "description",
            "title",
            "enum",
            "const",
            "anyOf",
            "allOf",
            "$ref",
            "$defs",
            "definitions",
            "default",
            "format",
            "minItems",
            "pattern");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    record Violation(String pointer, String code) {}

    static final class Report {
        private final boolean fitsOpenAiStrict;
        private final boolean fitsAnthropicStrict;
        private final List<Violation> openAiViolations;
        private final List<Violation> anthropicViolations;
        private final int objectDepth;
        private final int propertyCount;
        private final int enumCount;
        private final int stringBudget;
        private final int optionalParameters;
        private final int unionParameters;
        private final int oneOfCount;
        private final int fineTunedKeywordHits;
        private final List<String> fineTunedKeywordsFound;

        Report(
                boolean fitsOpenAiStrict,
                boolean fitsAnthropicStrict,
                List<Violation> openAiViolations,
                List<Violation> anthropicViolations,
                int objectDepth,
                int propertyCount,
                int enumCount,
                int stringBudget,
                int optionalParameters,
                int unionParameters,
                int oneOfCount,
                int fineTunedKeywordHits,
                List<String> fineTunedKeywordsFound) {
            this.fitsOpenAiStrict = fitsOpenAiStrict;
            this.fitsAnthropicStrict = fitsAnthropicStrict;
            this.openAiViolations = List.copyOf(openAiViolations);
            this.anthropicViolations = List.copyOf(anthropicViolations);
            this.objectDepth = objectDepth;
            this.propertyCount = propertyCount;
            this.enumCount = enumCount;
            this.stringBudget = stringBudget;
            this.optionalParameters = optionalParameters;
            this.unionParameters = unionParameters;
            this.oneOfCount = oneOfCount;
            this.fineTunedKeywordHits = fineTunedKeywordHits;
            this.fineTunedKeywordsFound = List.copyOf(fineTunedKeywordsFound);
        }

        boolean fitsOpenAiStrict() {
            return fitsOpenAiStrict;
        }

        boolean fitsAnthropicStrict() {
            return fitsAnthropicStrict;
        }

        List<Violation> openAiViolations() {
            return openAiViolations;
        }

        List<Violation> anthropicViolations() {
            return anthropicViolations;
        }

        int objectDepth() {
            return objectDepth;
        }

        int propertyCount() {
            return propertyCount;
        }

        int enumCount() {
            return enumCount;
        }

        int stringBudget() {
            return stringBudget;
        }

        int optionalParameters() {
            return optionalParameters;
        }

        int unionParameters() {
            return unionParameters;
        }

        int oneOfCount() {
            return oneOfCount;
        }

        int fineTunedKeywordHits() {
            return fineTunedKeywordHits;
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("OpenAI strict: ").append(fitsOpenAiStrict).append('\n');
            sb.append("Anthropic strict: ").append(fitsAnthropicStrict).append('\n');
            sb.append("Counts: objectDepth=")
                    .append(objectDepth)
                    .append(" propertyCount=")
                    .append(propertyCount)
                    .append(" enumCount=")
                    .append(enumCount)
                    .append(" stringBudget=")
                    .append(stringBudget)
                    .append(" optionalParameters=")
                    .append(optionalParameters)
                    .append(" unionParameters=")
                    .append(unionParameters)
                    .append(" oneOfCount=")
                    .append(oneOfCount)
                    .append(" fineTunedKeywordHits=")
                    .append(fineTunedKeywordHits)
                    .append('\n');
            if (!fineTunedKeywordsFound.isEmpty()) {
                sb.append("Fine-tuned-only keywords: ").append(fineTunedKeywordsFound).append('\n');
            }
            sb.append("OpenAI violations (").append(openAiViolations.size()).append("):\n");
            for (Violation v : openAiViolations) {
                sb.append("  ").append(v.pointer()).append(" ").append(v.code()).append('\n');
            }
            sb.append("Anthropic violations (").append(anthropicViolations.size()).append("):\n");
            for (Violation v : anthropicViolations) {
                sb.append("  ").append(v.pointer()).append(" ").append(v.code()).append('\n');
            }
            return sb.toString();
        }
    }

    Report check(String jsonSchema) {
        try {
            JsonNode root = MAPPER.readTree(jsonSchema);
            return check(root);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid JSON schema", e);
        }
    }

    Report check(JsonNode root) {
        Context ctx = new Context(root);
        ctx.walkRoot(root);
        if (ctx.maxObjectDepth > OPENAI_MAX_DEPTH) {
            ctx.addOpenAi("", "depth");
        }
        if (ctx.propertyCount > OPENAI_MAX_PROPERTIES) {
            ctx.addOpenAi("", "propertyCap");
        }
        if (ctx.enumCount > OPENAI_MAX_ENUM_VALUES) {
            ctx.addOpenAi("", "enumCap");
        }
        if (ctx.stringBudget > OPENAI_MAX_STRING_BUDGET) {
            ctx.addOpenAi("", "stringCap");
        }
        boolean openAiCapsOk = ctx.maxObjectDepth <= OPENAI_MAX_DEPTH
                && ctx.propertyCount <= OPENAI_MAX_PROPERTIES
                && ctx.enumCount <= OPENAI_MAX_ENUM_VALUES
                && ctx.stringBudget <= OPENAI_MAX_STRING_BUDGET
                && ctx.largeEnumStringOk;
        boolean anthropicCapsOk = ctx.optionalParameters <= ANTHROPIC_MAX_OPTIONAL_PARAMS
                && ctx.unionParameters <= ANTHROPIC_MAX_UNION_PARAMS;
        boolean fitsOpenAi = ctx.openAiViolations.isEmpty() && openAiCapsOk;
        boolean fitsAnthropic = ctx.anthropicViolations.isEmpty() && anthropicCapsOk;
        return new Report(
                fitsOpenAi,
                fitsAnthropic,
                ctx.openAiViolations,
                ctx.anthropicViolations,
                ctx.maxObjectDepth,
                ctx.propertyCount,
                ctx.enumCount,
                ctx.stringBudget,
                ctx.optionalParameters,
                ctx.unionParameters,
                ctx.oneOfCount,
                ctx.fineTunedKeywordHits,
                ctx.fineTunedKeywordsFound);
    }

    private static final class Context {
        final JsonNode documentRoot;
        final List<Violation> openAiViolations = new ArrayList<>();
        final List<Violation> anthropicViolations = new ArrayList<>();
        int maxObjectDepth;
        int propertyCount;
        int enumCount;
        int stringBudget;
        int optionalParameters;
        int unionParameters;
        int oneOfCount;
        int fineTunedKeywordHits;
        final List<String> fineTunedKeywordsFound = new ArrayList<>();
        boolean largeEnumStringOk = true;

        Context(JsonNode documentRoot) {
            this.documentRoot = documentRoot;
        }

        void walkRoot(JsonNode root) {
            if (root.has("anyOf") && isRootAnyOf(root)) {
                addOpenAi("", "root");
            } else if (!isObjectSchema(root)) {
                addOpenAi("", "root");
            } else if (root.has("type") && root.get("type").isTextual() && !"object".equals(root.get("type").asText())) {
                addOpenAi("", "root");
            }
            walkNode(root, "", 1, new HashSet<>(), new HashSet<>(), false);
            if (ctxAnthropicOptionalOver()) {
                addAnthropic("", "anthropicOptionalCap");
            }
            if (ctxAnthropicUnionOver()) {
                addAnthropic("", "anthropicUnionCap");
            }
        }

        private static boolean isRootAnyOf(JsonNode root) {
            return root.has("anyOf") && !root.has("properties");
        }

        boolean ctxAnthropicOptionalOver() {
            return optionalParameters > ANTHROPIC_MAX_OPTIONAL_PARAMS;
        }

        boolean ctxAnthropicUnionOver() {
            return unionParameters > ANTHROPIC_MAX_UNION_PARAMS;
        }

        void walkNode(
                JsonNode node,
                String pointer,
                int objectDepth,
                Set<String> refStack,
                Set<String> anthropicRefStack,
                boolean insideDefs) {
            if (node == null || node.isNull()) {
                return;
            }
            if (node.has("$ref")) {
                String ref = node.get("$ref").asText();
                if (!ref.startsWith("#")) {
                    addOpenAi(pointer, "externalRef");
                    addAnthropic(pointer, "externalRef");
                } else {
                    JsonNode target = resolveRef(documentRoot, ref);
                    if (target != null) {
                        if (refStack.contains(ref)) {
                            addAnthropic(pointer, "recursiveRef");
                        } else {
                            Set<String> nextOpenAi = new HashSet<>(refStack);
                            nextOpenAi.add(ref);
                            Set<String> nextAnthropic = new HashSet<>(anthropicRefStack);
                            nextAnthropic.add(ref);
                            walkNode(
                                    target,
                                    pointer + "/$ref->" + ref,
                                    objectDepth,
                                    nextOpenAi,
                                    nextAnthropic,
                                    insideDefs);
                        }
                    }
                }
                if (node.size() == 1) {
                    return;
                }
            }

            checkKeywords(node, pointer);
            checkEmptySchema(node, pointer);

            if (node.has("const") && node.get("const").isTextual()) {
                stringBudget += node.get("const").asText().length();
            }

            if (node.has("enum")) {
                accumulateEnum(node.get("enum"), pointer);
            }

            for (Iterator<Map.Entry<String, JsonNode>> it = node.fields(); it.hasNext(); ) {
                Map.Entry<String, JsonNode> field = it.next();
                String key = field.getKey();
                if ("properties".equals(key) && field.getValue().isObject()) {
                    JsonNode props = field.getValue();
                    propertyCount += props.size();
                    for (Iterator<String> pit = props.fieldNames(); pit.hasNext(); ) {
                        String propName = pit.next();
                        stringBudget += propName.length();
                    }
                }
                if ("$defs".equals(key) && field.getValue().isObject()) {
                    JsonNode defs = field.getValue();
                    for (Iterator<String> dit = defs.fieldNames(); dit.hasNext(); ) {
                        String defName = dit.next();
                        stringBudget += defName.length();
                        walkNode(
                                defs.get(defName),
                                pointer + "/$defs/" + escapeToken(defName),
                                objectDepth,
                                refStack,
                                anthropicRefStack,
                                true);
                    }
                }
                if ("definitions".equals(key) && field.getValue().isObject()) {
                    JsonNode defs = field.getValue();
                    for (Iterator<String> dit = defs.fieldNames(); dit.hasNext(); ) {
                        String defName = dit.next();
                        stringBudget += defName.length();
                        walkNode(
                                defs.get(defName),
                                pointer + "/definitions/" + escapeToken(defName),
                                objectDepth,
                                refStack,
                                anthropicRefStack,
                                true);
                    }
                }
            }

            boolean objectNode = isObjectSchema(node);
            if (objectNode) {
                maxObjectDepth = Math.max(maxObjectDepth, objectDepth);
                checkObjectConstraints(node, pointer);
                countAnthropicParameters(node, pointer);

                if (node.has("properties") && node.get("properties").isObject()) {
                    JsonNode props = node.get("properties");
                    props.fields()
                            .forEachRemaining(e -> walkNode(
                                    e.getValue(),
                                    pointer + "/properties/" + escapeToken(e.getKey()),
                                    objectDepth + 1,
                                    refStack,
                                    anthropicRefStack,
                                    insideDefs));
                }
            }

            if (node.has("items")) {
                walkNode(node.get("items"), pointer + "/items", objectDepth, refStack, anthropicRefStack, insideDefs);
            }
            if (node.has("anyOf")) {
                visitCombinator(node.get("anyOf"), pointer + "/anyOf", objectDepth, refStack, anthropicRefStack);
                checkAnthropicAnyOfWithTypeOrProperties(node, pointer);
            }
            if (node.has("oneOf")) {
                oneOfCount++;
                addOpenAi(pointer, "oneOf");
                addAnthropic(pointer, "oneOf");
                visitCombinator(node.get("oneOf"), pointer + "/oneOf", objectDepth, refStack, anthropicRefStack);
            }
            if (node.has("allOf")) {
                visitCombinator(node.get("allOf"), pointer + "/allOf", objectDepth, refStack, anthropicRefStack);
                checkAnthropicAllOf(node, pointer);
            }
            if (node.has("patternProperties") && node.get("patternProperties").isObject()) {
                JsonNode pp = node.get("patternProperties");
                pp.fields().forEachRemaining(e -> {
                    if (isAnthropicRegexViolation(e.getKey())) {
                        addAnthropic(pointer + "/patternProperties/" + escapeToken(e.getKey()), "anthropicRegex");
                    }
                    walkNode(
                            e.getValue(),
                            pointer + "/patternProperties/" + escapeToken(e.getKey()),
                            objectDepth,
                            refStack,
                            anthropicRefStack,
                            insideDefs);
                });
            }
        }

        void visitCombinator(
                JsonNode array,
                String pointer,
                int objectDepth,
                Set<String> refStack,
                Set<String> anthropicRefStack) {
            if (!array.isArray()) {
                return;
            }
            for (int i = 0; i < array.size(); i++) {
                walkNode(
                        array.get(i),
                        pointer + "/" + i,
                        objectDepth,
                        refStack,
                        anthropicRefStack,
                        false);
            }
        }

        void checkKeywords(JsonNode node, String pointer) {
            node.fieldNames().forEachRemaining(key -> {
                if (OPENAI_UNSUPPORTED_COMPOSITION.contains(key)) {
                    addOpenAi(pointer, key);
                }
                if (!OPENAI_ALLOWED_KEYWORDS.contains(key)
                        && !OPENAI_UNSUPPORTED_COMPOSITION.contains(key)
                        && !"oneOf".equals(key)) {
                    addOpenAi(pointer, "unlistedKeyword");
                }
                if (OPENAI_FINE_TUNED_ONLY.contains(key)) {
                    fineTunedKeywordHits++;
                    if (!fineTunedKeywordsFound.contains(key)) {
                        fineTunedKeywordsFound.add(key);
                    }
                }
                checkAnthropicKeyword(node, pointer, key);
            });
        }

        void checkAnthropicKeyword(JsonNode node, String pointer, String key) {
            if ("not".equals(key)
                    || "dependentRequired".equals(key)
                    || "dependentSchemas".equals(key)
                    || "if".equals(key)
                    || "then".equals(key)
                    || "else".equals(key)
                    || "oneOf".equals(key)) {
                if (!"oneOf".equals(key)) {
                    addAnthropic(pointer, "unlistedKeyword");
                }
            } else if ("minimum".equals(key)
                    || "maximum".equals(key)
                    || "multipleOf".equals(key)
                    || "exclusiveMinimum".equals(key)
                    || "exclusiveMaximum".equals(key)) {
                addAnthropic(pointer, "numericConstraint");
            } else if ("minLength".equals(key) || "maxLength".equals(key)) {
                addAnthropic(pointer, "stringLength");
            } else if ("maxItems".equals(key)) {
                addAnthropic(pointer, "maxItems");
            } else if ("minItems".equals(key)) {
                int v = node.get("minItems").asInt(-1);
                if (v != 0 && v != 1) {
                    addAnthropic(pointer, "minItems");
                }
            } else if ("uniqueItems".equals(key)) {
                addAnthropic(pointer, "unlistedKeyword");
            } else if ("patternProperties".equals(key)) {
                addAnthropic(pointer, "patternProperties");
            } else if ("pattern".equals(key)) {
                String pattern = node.get("pattern").asText("");
                if (isAnthropicRegexViolation(pattern)) {
                    addAnthropic(pointer, "anthropicRegex");
                }
            } else if (!ANTHROPIC_ALLOWED_KEYWORDS.contains(key)
                    && !Set.of("oneOf", "not").contains(key)) {
                if (!OPENAI_ALLOWED_KEYWORDS.contains(key) && !OPENAI_UNSUPPORTED_COMPOSITION.contains(key)) {
                    addAnthropic(pointer, "unlistedKeyword");
                }
            }
        }

        void checkEmptySchema(JsonNode node, String pointer) {
            if (node.has("type")
                    || node.has("enum")
                    || node.has("const")
                    || node.has("anyOf")
                    || node.has("oneOf")
                    || node.has("allOf")
                    || node.has("$ref")
                    || (node.has("properties") && node.get("properties").size() > 0)) {
                return;
            }
            if (node.isObject()) {
                addOpenAi(pointer, "emptySchema");
                addAnthropic(pointer, "emptySchema");
            }
        }

        void checkObjectConstraints(JsonNode node, String pointer) {
            JsonNode ap = node.get("additionalProperties");
            if (ap == null || !ap.isBoolean() || ap.booleanValue()) {
                addOpenAi(pointer, "additionalProperties");
            }
            if (ap == null || !ap.isBoolean() || ap.booleanValue()) {
                addAnthropic(pointer, "additionalProperties");
            }
            JsonNode props = node.get("properties");
            if (props != null && props.isObject() && props.size() > 0) {
                JsonNode required = node.get("required");
                Set<String> requiredNames = new HashSet<>();
                if (required != null && required.isArray()) {
                    required.forEach(r -> requiredNames.add(r.asText()));
                } else {
                    addOpenAi(pointer, "required");
                }
                Set<String> propNames = new HashSet<>();
                props.fieldNames().forEachRemaining(propNames::add);
                for (String propName : propNames) {
                    if (!requiredNames.contains(propName)) {
                        addOpenAi(pointer + "/properties/" + escapeToken(propName), "required");
                    }
                }
                for (String req : requiredNames) {
                    if (!propNames.contains(req)) {
                        addOpenAi(pointer + "/required", "required");
                    }
                }
            }
        }

        void countAnthropicParameters(JsonNode node, String pointer) {
            if (!node.has("properties") || !node.get("properties").isObject()) {
                return;
            }
            JsonNode props = node.get("properties");
            Set<String> required = new HashSet<>();
            if (node.has("required") && node.get("required").isArray()) {
                node.get("required").forEach(r -> required.add(r.asText()));
            }
            props.fields().forEachRemaining(e -> {
                String name = e.getKey();
                JsonNode schema = e.getValue();
                if (!required.contains(name)) {
                    optionalParameters++;
                }
                if (isUnionSchema(schema)) {
                    unionParameters++;
                }
            });
        }

        void checkAnthropicAnyOfWithTypeOrProperties(JsonNode node, String pointer) {
            if (node.has("anyOf") && (node.has("type") || node.has("properties"))) {
                addAnthropic(pointer, "anyOfWithTypeOrProperties");
            }
        }

        void checkAnthropicAllOf(JsonNode node, String pointer) {
            if (!node.has("allOf") || !node.get("allOf").isArray()) {
                return;
            }
            JsonNode branches = node.get("allOf");
            if (branches.size() < 2) {
                return;
            }
            Set<String> types = new HashSet<>();
            int branchesWithNestedComposition = 0;
            for (JsonNode branch : branches) {
                if (branch.has("type")) {
                    JsonNode t = branch.get("type");
                    if (t.isTextual()) {
                        types.add(t.asText());
                    } else if (t.isArray()) {
                        t.forEach(x -> types.add(x.asText()));
                    }
                }
                if (branch.has("$ref") || branch.has("anyOf") || branch.has("allOf")) {
                    branchesWithNestedComposition++;
                }
            }
            if (types.size() > 1) {
                addAnthropic(pointer + "/allOf", "allOfConflictingTypes");
            }
            if (branchesWithNestedComposition >= 1) {
                addAnthropic(pointer + "/allOf", "allOfNestedComposition");
            }
        }

        void accumulateEnum(JsonNode enumNode, String pointer) {
            if (!enumNode.isArray()) {
                return;
            }
            int stringEnumLen = 0;
            int stringEnumCount = 0;
            for (JsonNode v : enumNode) {
                enumCount++;
                if (v.isTextual()) {
                    stringBudget += v.asText().length();
                    stringEnumLen += v.asText().length();
                    stringEnumCount++;
                }
            }
            if (stringEnumCount > OPENAI_LARGE_ENUM_THRESHOLD && stringEnumLen > OPENAI_LARGE_ENUM_MAX_STRING_LEN) {
                largeEnumStringOk = false;
                addOpenAi(pointer, "enumStringCap");
            }
        }

        void addOpenAi(String pointer, String code) {
            openAiViolations.add(new Violation(pointer, code));
        }

        void addAnthropic(String pointer, String code) {
            anthropicViolations.add(new Violation(pointer, code));
        }
    }

    private static boolean isObjectSchema(JsonNode node) {
        if (node.has("properties")) {
            return true;
        }
        if (node.has("type")) {
            JsonNode type = node.get("type");
            if (type.isTextual() && "object".equals(type.asText())) {
                return true;
            }
            if (type.isArray()) {
                for (JsonNode t : type) {
                    if ("object".equals(t.asText())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isUnionSchema(JsonNode schema) {
        if (schema.has("anyOf") || schema.has("oneOf")) {
            return true;
        }
        if (schema.has("type") && schema.get("type").isArray()) {
            return true;
        }
        return false;
    }

    private static boolean isAnthropicRegexViolation(String pattern) {
        return pattern.contains("\\p{")
                || pattern.contains("(?=")
                || pattern.contains("(?!")
                || pattern.contains("(?<=")
                || pattern.contains("(?<!")
                || pattern.matches(".*\\\\[1-9].*")
                || pattern.contains("\\b")
                || pattern.contains("\\B");
    }

    private static JsonNode resolveRef(JsonNode root, String ref) {
        if (!ref.startsWith("#")) {
            return null;
        }
        String path = ref.substring(1);
        if (path.isEmpty()) {
            return root;
        }
        if (!path.startsWith("/")) {
            return null;
        }
        String[] tokens = path.substring(1).split("/");
        JsonNode current = root;
        for (String raw : tokens) {
            String token = unescapeToken(raw);
            if (current == null) {
                return null;
            }
            current = current.get(token);
        }
        return current;
    }

    static String escapeToken(String token) {
        return token.replace("~", "~0").replace("/", "~1");
    }

    private static String unescapeToken(String token) {
        return token.replace("~1", "/").replace("~0", "~");
    }
}