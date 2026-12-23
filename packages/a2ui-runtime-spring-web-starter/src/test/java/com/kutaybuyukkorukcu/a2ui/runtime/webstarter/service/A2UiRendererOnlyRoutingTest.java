package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionId;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiFunctionResult;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiRendererToAgentMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.policy.A2UiActionPolicy;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.policy.A2UiSurfacePolicy;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class A2UiRendererOnlyRoutingTest {

    private static final String HOST = "https://example.com/catalogs/host/1.0";

    private final AtomicInteger invokes = new AtomicInteger();

    @Test
    void forwardedRendererOnlyCallRunsTheRegisteredBean() {
        A2UiActionService service = service();

        A2UiMessage.AgentFunctionResponse executed =
                response(service.handleClientEvent(call("c-zip", "lookupZip"), "r1", A2UiCallerScope.ANONYMOUS));
        A2UiMessage.AgentFunctionResponse schemaOnly =
                response(service.handleClientEvent(call("c-schema", "schemaOnly"), "r2", A2UiCallerScope.ANONYMOUS));

        assertThat(executed.functionCallId()).isEqualTo("c-zip");
        assertThat(executed.value()).isEqualTo("94105");
        assertThat(invokes).hasValue(1);
        assertThat(schemaOnly.functionCallId()).isEqualTo("c-schema");
        assertThat(schemaOnly.errorCode()).isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
    }

    private A2UiActionService service() {
        A2UiCatalogRegistry catalogs = A2UiCatalogRegistry.withContributions(
                A2UiCatalogRegistry.shared(), List.of(new A2UiCatalogContribution() {
                    @Override
                    public String catalogId() {
                        return HOST;
                    }

                    @Override
                    public Map<String, Map<String, Object>> componentSchemas() {
                        return Map.of("Note", Map.of("type", "object"));
                    }

                    @Override
                    public Map<String, Map<String, Object>> functions() {
                        return Map.of("lookupZip", Map.of(), "schemaOnly", Map.of());
                    }
                }));
        A2UiAgentFunction lookupZip = new A2UiAgentFunction() {
            @Override
            public A2UiFunctionId id() {
                return new A2UiFunctionId(HOST, "lookupZip");
            }

            @Override
            public A2UiFunctionResult invoke(A2UiAgentFunctionRequest request) {
                invokes.incrementAndGet();
                return new A2UiFunctionResult.Ok("94105");
            }
        };
        return new A2UiActionService(
                List.of(),
                A2UiRuntimeMetrics.noop(),
                mock(A2UiMessageValidator.class),
                A2UiActionAllowList.empty(),
                A2UiActionPolicy.none(),
                A2UiSurfacePolicy.none(),
                catalogs,
                new A2UiAgentFunctionRegistry(List.of(lookupZip), catalogs),
                List.of(),
                new A2UiIngressDeduper(),
                new A2UiPendingRendererCalls());
    }

    private static A2UiRendererToAgentMessage call(String functionCallId, String name) {
        return A2UiRendererToAgentMessage.callAgentFunction(
                new A2UiRendererToAgentMessage.CallAgentFunction("main", functionCallId, HOST, name, Map.of()));
    }

    private static A2UiMessage.AgentFunctionResponse response(A2UiIngressResult result) {
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.messages()).hasSize(1);
        return (A2UiMessage.AgentFunctionResponse) result.messages().get(0);
    }
}
