package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OpenAiStrictSchemaComplianceTest {

    private final OpenAiStrictSchemaChecker checker = new OpenAiStrictSchemaChecker();
    private final A2UiCatalogRegistry shared = A2UiCatalogRegistry.shared();
    private final A2UiToolSchemaGenerator generator = new A2UiToolSchemaGenerator(shared);
    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    @Test
    void fixtureSchemasExerciseCheckerRules() {
        assertThat(checker.check(A2UiDynamicTools.GENERATE_A2UI_INPUT_SCHEMA).fitsOpenAiStrict()).isTrue();
        assertThat(checker.check(A2UiDynamicTools.GENERATE_A2UI_INPUT_SCHEMA).fitsAnthropicStrict()).isTrue();

        String missingRequired =
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}},\"additionalProperties\":false}";
        OpenAiStrictSchemaChecker.Report missingRequiredReport = checker.check(missingRequired);
        assertThat(missingRequiredReport.fitsOpenAiStrict()).isFalse();
        assertThat(missingRequiredReport.fitsAnthropicStrict())
                .as("Anthropic allows optional properties under the cap of 24")
                .isTrue();
        assertThat(missingRequiredReport.optionalParameters()).isEqualTo(1);

        String withRequired =
                "{\"type\":\"object\",\"properties\":{\"a\":{\"type\":\"string\"}},\"required\":[\"a\"],\"additionalProperties\":false}";
        assertThat(checker.check(withRequired).fitsOpenAiStrict()).isTrue();
        assertThat(checker.check(withRequired).fitsAnthropicStrict()).isTrue();

        String openObject =
                "{\"type\":\"object\",\"properties\":{},\"additionalProperties\":true}";
        assertThat(checker.check(openObject).fitsOpenAiStrict()).isFalse();
        assertThat(checker.check(openObject).fitsAnthropicStrict()).isFalse();

        String oneOfSchema =
                "{\"type\":\"object\",\"properties\":{\"x\":{\"oneOf\":[{\"type\":\"string\"},{\"type\":\"number\"}]}},\"required\":[\"x\"],\"additionalProperties\":false}";
        assertThat(checker.check(oneOfSchema).fitsOpenAiStrict()).isFalse();
        assertThat(checker.check(oneOfSchema).fitsAnthropicStrict()).isFalse();

        String rootAnyOf = "{\"anyOf\":[{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}]}";
        assertThat(checker.check(rootAnyOf).fitsOpenAiStrict()).isFalse();

        String nestedAnyOf = """
                {"type":"object","properties":{"branch":{"anyOf":[\
                {"type":"object","properties":{"a":{"type":"string"}},\
                "required":["a"],"additionalProperties":false},\
                {"type":"object","properties":{"b":{"type":"string"}},\
                "required":["b"],"additionalProperties":false}]}},\
                "required":["branch"],"additionalProperties":false}""";
        assertThat(checker.check(nestedAnyOf).fitsOpenAiStrict()).isTrue();

        String withSchemaKeyword =
                "{\"$schema\":\"https://json-schema.org/draft/2020-12/schema\",\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}";
        assertThat(checker.check(withSchemaKeyword).fitsOpenAiStrict()).isFalse();

        OpenAiStrictSchemaChecker.Report depth11 = checker.check(buildNestedObjectDepth(11));
        OpenAiStrictSchemaChecker.Report depth10 = checker.check(buildNestedObjectDepth(10));
        assertThat(depth11.objectDepth()).isEqualTo(11);
        assertThat(depth11.fitsOpenAiStrict()).isFalse();
        assertThat(depth10.objectDepth()).isEqualTo(10);
        assertThat(depth10.fitsOpenAiStrict()).isTrue();

        String allOfWithRef = """
                {"type":"object","additionalProperties":false,"allOf":[\
                {"$ref":"#/$defs/a"},\
                {"type":"object","properties":{"b":{"type":"string"}},"required":["b"],"additionalProperties":false}\
                ],"$defs":{"a":{"type":"object","properties":{"c":{"type":"string"}},"required":["c"],"additionalProperties":false}}}""";
        OpenAiStrictSchemaChecker.Report allOfReport = checker.check(allOfWithRef);
        assertThat(allOfReport.openAiViolations())
                .filteredOn(v -> "allOf".equals(v.code()))
                .hasSize(1);
        assertThat(allOfReport.anthropicViolations())
                .extracting(OpenAiStrictSchemaChecker.Violation::code)
                .contains("allOfNestedComposition");

        String optionalUnionSibling = """
                {"type":"object","properties":{\
                "u":{"anyOf":[{"type":"string"},{"type":"null"}]},\
                "v":{"type":"string"}},\
                "required":["u"],"additionalProperties":false}""";
        OpenAiStrictSchemaChecker.Report unionReport = checker.check(optionalUnionSibling);
        assertThat(unionReport.optionalParameters()).isEqualTo(1);
        assertThat(unionReport.unionParameters()).isEqualTo(1);
    }

    @Test
    void dumpsAndEvaluatesDynamicComposeToolSchemas() throws Exception {
        String generateSchema = A2UiDynamicTools.GENERATE_A2UI_INPUT_SCHEMA;
        String basicRender = generator.renderA2UiInputSchema(A2UiCatalogIds.BASIC_V1);

        A2UiCatalogContribution showcaseHostLike = new A2UiCatalogContribution() {
            @Override
            public String catalogId() {
                return A2UiCatalogIds.BASIC_V1;
            }

            @Override
            public Map<String, Map<String, Object>> componentSchemas() {
                return Map.of();
            }
        };
        A2UiCatalogRegistry showcaseRegistry =
                A2UiCatalogRegistry.withContributions(shared, List.of(showcaseHostLike));
        String showcaseRender = new A2UiToolSchemaGenerator(showcaseRegistry).renderA2UiInputSchema(A2UiCatalogIds.BASIC_V1);

        assertThat(showcaseRender).isEqualTo(basicRender);

        Path outDir = Path.of("target/strict-schemas");
        Files.createDirectories(outDir);
        writePretty(outDir.resolve("generateA2Ui.json"), generateSchema);
        writePretty(outDir.resolve("renderA2Ui-basic-v1.json"), basicRender);
        writePretty(outDir.resolve("renderA2Ui-showcase-host.json"), showcaseRender);

        OpenAiStrictSchemaChecker.Report generateReport = checker.check(generateSchema);
        OpenAiStrictSchemaChecker.Report basicRenderReport = checker.check(basicRender);

        System.out.println("=== generateA2Ui ===\n" + generateReport);
        System.out.println("=== renderA2Ui basic v1.0 ===\n" + basicRenderReport);

        assertThat(generateReport.fitsOpenAiStrict()).isTrue();
        assertThat(generateReport.fitsAnthropicStrict()).isTrue();

        assertThat(basicRenderReport.fitsOpenAiStrict()).isFalse();
        assertThat(basicRenderReport.fitsAnthropicStrict()).isFalse();

        List<String> openAiCodes =
                basicRenderReport.openAiViolations().stream()
                        .map(OpenAiStrictSchemaChecker.Violation::code)
                        .toList();
        assertThat(openAiCodes).contains("oneOf", "additionalProperties", "required", "unlistedKeyword", "emptySchema", "externalRef");
        assertThat(openAiCodes.stream().filter("oneOf"::equals).count()).isEqualTo(14);
        assertThat(openAiCodes.stream().filter("additionalProperties"::equals).count()).isEqualTo(26);
        assertThat(openAiCodes.stream().filter("required"::equals).count()).isEqualTo(65);
        assertThat(openAiCodes.stream().filter("unlistedKeyword"::equals).count()).isEqualTo(13);
        assertThat(openAiCodes.stream().filter("emptySchema"::equals).count()).isEqualTo(5);
        assertThat(openAiCodes.stream().filter("externalRef"::equals).count()).isEqualTo(5);

        List<String> anthropicCodes =
                basicRenderReport.anthropicViolations().stream()
                        .map(OpenAiStrictSchemaChecker.Violation::code)
                        .toList();
        assertThat(anthropicCodes).doesNotContain("required", "anthropicUnionCap");
        assertThat(anthropicCodes.stream().filter("additionalProperties"::equals).count()).isEqualTo(26);
        assertThat(anthropicCodes.stream().filter("oneOf"::equals).count()).isEqualTo(14);
        assertThat(anthropicCodes.stream().filter("emptySchema"::equals).count()).isEqualTo(5);
        assertThat(anthropicCodes.stream().filter("externalRef"::equals).count()).isEqualTo(5);
        assertThat(anthropicCodes.stream().filter("unlistedKeyword"::equals).count()).isEqualTo(1);
        assertThat(anthropicCodes.stream().filter("patternProperties"::equals).count()).isEqualTo(1);
        assertThat(anthropicCodes.stream().filter("anthropicRegex"::equals).count()).isEqualTo(1);
        assertThat(anthropicCodes.stream().filter("numericConstraint"::equals).count()).isEqualTo(1);
        assertThat(anthropicCodes.stream().filter("anthropicOptionalCap"::equals).count()).isEqualTo(1);

        assertThat(basicRenderReport.objectDepth()).isEqualTo(5);
        assertThat(basicRenderReport.propertyCount()).isEqualTo(101);
        assertThat(basicRenderReport.enumCount()).isEqualTo(104);
        assertThat(basicRenderReport.stringBudget()).isEqualTo(1379);
        assertThat(basicRenderReport.optionalParameters()).isEqualTo(63);
        assertThat(basicRenderReport.unionParameters()).isEqualTo(14);
    }

    private void writePretty(Path path, String json) throws Exception {
        Files.writeString(path, mapper.writeValueAsString(mapper.readTree(json)));
    }

    private static String buildNestedObjectDepth(int depth) {
        if (depth < 1) {
            throw new IllegalArgumentException("depth must be >= 1");
        }
        StringBuilder inner = new StringBuilder("{\"type\":\"string\"}");
        for (int level = depth; level > 1; level--) {
            inner = new StringBuilder("{\"type\":\"object\",\"properties\":{\"n")
                    .append(level)
                    .append("\":")
                    .append(inner)
                    .append("},\"required\":[\"n")
                    .append(level)
                    .append("\"],\"additionalProperties\":false}");
        }
        return "{\"type\":\"object\",\"properties\":{\"n1\":"
                + inner
                + "},\"required\":[\"n1\"],\"additionalProperties\":false}";
    }
}