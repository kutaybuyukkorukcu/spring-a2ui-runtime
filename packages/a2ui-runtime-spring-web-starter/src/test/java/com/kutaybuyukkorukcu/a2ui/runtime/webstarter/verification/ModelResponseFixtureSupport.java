package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.verification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiDiagnostic;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.DynamicA2UiPromptProvider;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEventCollector;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.A2UiDynamicTools;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool.DynamicRenderSession;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class ModelResponseFixtureSupport {

    public static final String NEGOTIATED_SURFACE_ID = "main";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ModelResponseFixtureSupport() {
    }

    public static List<ModelResponseFixture> loadAll() throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath:model-responses/*.json");
        List<ModelResponseFixture> fixtures = new ArrayList<>();
        for (Resource resource : resources) {
            fixtures.add(load(resource));
        }
        fixtures.sort(Comparator.comparing(ModelResponseFixture::id));
        return List.copyOf(fixtures);
    }

    public static ModelResponseFixture load(String id) throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource resource = resolver.getResource("classpath:model-responses/" + id + ".json");
        if (!resource.exists()) {
            throw new IOException("Missing model response fixture: " + id);
        }
        return load(resource);
    }

    public static A2UiDynamicTools offlineTools() {
        ChatModel unused = prompt -> {
            throw new UnsupportedOperationException("replay does not call the model");
        };
        return new A2UiDynamicTools(
                ChatClient.builder(unused),
                List.of(),
                new DynamicA2UiPromptProvider(),
                new A2UiDynamicAssemblyService(new A2UiDynamicComponentNormalizer(), new A2UiMessageValidator()),
                A2UiRuntimeMetrics.noop(),
                A2UiCatalogRegistry.shared());
    }

    public static ReplayOutcome replayRender(A2UiDynamicTools tools, ModelResponseFixture.RenderPayload payload,
            String catalogId) {
        DynamicRenderSession session = new DynamicRenderSession(
                NEGOTIATED_SURFACE_ID,
                catalogId,
                "replay",
                null,
                A2UiRuntimeEventCollector.DISABLED);
        ToolContext toolContext = new ToolContext(Map.of(A2UiDynamicTools.SESSION_CONTEXT_KEY, session));
        try {
            tools.renderA2Ui(
                    payload.surfaceId(),
                    payload.root(),
                    payload.components(),
                    payload.data(),
                    toolContext);
            if (!session.hasRenderedMessages()) {
                return ReplayOutcome.rejected(null, List.of());
            }
            return ReplayOutcome.accepted(session.renderedMessages());
        } catch (SurfaceExecutionException ex) {
            return ReplayOutcome.rejected(ex.getErrorCode(), diagnostics(ex));
        }
    }

    private static ModelResponseFixture load(Resource resource) throws IOException {
        try (InputStream in = resource.getInputStream()) {
            ModelResponseFixture fixture = MAPPER.readValue(in, ModelResponseFixture.class);
            if (fixture.id() == null || fixture.id().isBlank()) {
                throw new IOException("Fixture id is required in " + resource.getFilename());
            }
            if (fixture.renderSequence().isEmpty()) {
                throw new IOException("Fixture " + fixture.id() + " has no render payload");
            }
            return fixture;
        }
    }

    private static List<A2UiDiagnostic> diagnostics(SurfaceExecutionException ex) {
        if (!(ex.getDetails() instanceof List<?> details)) {
            return List.of();
        }
        List<A2UiDiagnostic> diagnostics = new ArrayList<>();
        for (Object item : details) {
            if (item instanceof A2UiDiagnostic diagnostic) {
                diagnostics.add(diagnostic);
            }
        }
        return List.copyOf(diagnostics);
    }

    public record ReplayOutcome(String errorCode, List<A2UiMessage> messages, List<A2UiDiagnostic> diagnostics) {

        static ReplayOutcome accepted(List<A2UiMessage> messages) {
            return new ReplayOutcome(null, List.copyOf(messages), List.of());
        }

        static ReplayOutcome rejected(String errorCode, List<A2UiDiagnostic> diagnostics) {
            return new ReplayOutcome(errorCode, List.of(), List.copyOf(diagnostics));
        }

        public boolean accepted() {
            return errorCode == null && !messages.isEmpty();
        }

        public List<String> diagnosticCodes() {
            return diagnostics.stream().map(A2UiDiagnostic::code).toList();
        }
    }
}
