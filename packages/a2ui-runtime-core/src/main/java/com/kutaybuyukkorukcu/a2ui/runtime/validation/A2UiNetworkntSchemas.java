package com.kutaybuyukkorukcu.a2ui.runtime.validation;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.networknt.schema.regex.JoniRegularExpressionFactory;
import com.networknt.schema.resource.ClasspathResourceLoader;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import tools.jackson.databind.json.JsonMapper;

/**
 * Centralizes networknt json-schema-validator 3.x setup and Jackson 2 → tools.jackson bridging for
 * catalog and vendored A2UI protocol schemas.
 */
public final class A2UiNetworkntSchemas {

    private static final JsonMapper NETWORKNT_MAPPER = JsonMapper.builder().build();
    private static final String CATALOG_ALIAS = "https://a2ui.org/specification/v1_0/catalog.json";

    private A2UiNetworkntSchemas() {}

    public static SchemaRegistry draft202012Registry(String catalogAliasJson) {
        return SchemaRegistry.builder()
                .defaultDialectId(SpecificationVersion.DRAFT_2020_12.getDialectId())
                .schemaRegistryConfig(joniConfig())
                .schemaLoader(loader -> loader
                        .resourceLoaders(resources -> resources
                                .add(ClasspathResourceLoader.getInstance())
                                .resources(Map.of(CATALOG_ALIAS, catalogAliasJson)))
                        .schemaIdResolvers(resolvers -> resolvers.mappings(
                                prefixPredicate(),
                                protocolClasspathMapper())))
                .build();
    }

    public static SchemaRegistry draft7Registry() {
        return SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_7,
                builder -> builder.schemaRegistryConfig(joniConfig()));
    }

    public static SchemaRegistry inlineDraft202012Registry() {
        return SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12,
                builder -> builder.schemaRegistryConfig(joniConfig()));
    }

    /** Pinned {@code agent_to_renderer.json} root; same compilation path as {@link #schemaFromJacksonTree}. */
    public static Schema pinnedAgentToRendererSchema(SchemaRegistry registry, JsonNode schemaRoot)
            throws JsonProcessingException {
        return schemaFromJacksonTree(registry, schemaRoot);
    }

    public static Schema schemaFromJacksonTree(SchemaRegistry registry, JsonNode schemaRoot)
            throws JsonProcessingException {
        return registry.getSchema(toNetworkntNode(schemaRoot));
    }

    public static List<Error> validate(Schema schema, JsonNode instance) throws JsonProcessingException {
        return schema.validate(toNetworkntNode(instance));
    }

    public static tools.jackson.databind.JsonNode toNetworkntNode(JsonNode jackson2)
            throws JsonProcessingException {
        if (jackson2 == null) {
            return NETWORKNT_MAPPER.nullNode();
        }
        return NETWORKNT_MAPPER.readTree(jackson2.toString());
    }

    public static String catalogAlias() {
        return CATALOG_ALIAS;
    }

    private static SchemaRegistryConfig joniConfig() {
        return SchemaRegistryConfig.builder()
                .regularExpressionFactory(JoniRegularExpressionFactory.getInstance())
                .build();
    }

    private static java.util.function.Predicate<String> prefixPredicate() {
        return iri -> iri.startsWith("https://a2ui.org/specification/v1_0/") && !iri.contains("catalog.json");
    }

    private static Function<String, String> protocolClasspathMapper() {
        String prefix = "https://a2ui.org/specification/v1_0/";
        return iri -> "classpath:META-INF/a2ui/v1/" + iri.substring(prefix.length());
    }
}