package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class A2UiRendererCallGuardTest {

    private static final String HOST = "https://example.com/catalogs/host/1.0";
    private static final String OTHER = "https://example.com/catalogs/other/1.0";

    private final A2UiCatalogRegistry catalogs = A2UiCatalogRegistry.withContributions(
            A2UiCatalogRegistry.shared(),
            List.of(
                    catalog(HOST, Map.of(
                            "notify", Map.of("allowedCallers", "rendererOrAgent"),
                            "peek", Map.of("allowedCallers", "agentOnly"),
                            "screenSize", Map.of("allowedCallers", "rendererOrAgent"),
                            "formatString", Map.of("allowedCallers", "rendererOrAgent"),
                            "localOnly", Map.of())),
                    catalog(OTHER, Map.of(
                            "notify", Map.of("allowedCallers", "rendererOrAgent"),
                            "localOnly", Map.of("allowedCallers", "rendererOrAgent")))));

    private final A2UiRendererCallGuard guard = new A2UiRendererCallGuard(catalogs, new A2UiPendingRendererCalls());

    @Test
    void nestedCallsFollowTheAgentCallerBoundary() {
        String topLevelCode = invalidCode(() -> emit(call(HOST, "localOnly", Map.of())));

        assertDoesNotThrow(() -> emit(notify(HOST, Map.of(
                "token", Map.of("@call", "peek", "catalogId", HOST),
                "size", Map.of("@call", "screenSize", "catalogId", HOST)))));
        assertThat(invalidCode(() -> emit(notify(HOST, Map.of(
                "message", Map.of(
                        "@call", "formatString",
                        "catalogId", A2UiCatalogIds.BASIC_V1,
                        "args", Map.of("value", "Saved"))))))).isEqualTo(topLevelCode);
        assertThat(invalidCode(() -> emit(notify(HOST, Map.of(
                "items", List.of(Map.of("deep", Map.of(
                        "@call", "screenSize",
                        "catalogId", HOST,
                        "args", Map.of("inner", Map.of("@call", "localOnly", "catalogId", HOST)))))))))).isEqualTo(topLevelCode);
    }

    @Test
    void nestedUserActivationCallIsRejected() {
        assertThat(invalidCode(() -> emit(notify(HOST, Map.of(
                "link", Map.of(
                        "@call", "openUrl",
                        "catalogId", A2UiCatalogIds.BASIC_V1,
                        "args", Map.of("url", "https://example.com")))))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
    }

    @Test
    void nestedCallWithoutCatalogIdRunsInTheCallCatalogWhenNoSurfaceIsNamed() {
        assertDoesNotThrow(() -> emit(notify(OTHER, Map.of("value", Map.of("@call", "localOnly")))));
        assertThat(invalidCode(() -> emit(notify(HOST, Map.of("value", Map.of("@call", "localOnly"))))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
    }

    @Test
    void nestedCallWithoutCatalogIdRunsInTheSurfaceDefaultFromTheSameBatch() {
        A2UiMessage.CallRendererFunction onSurface = new A2UiMessage.CallRendererFunction(
                "s1", null, OTHER, "notify", Map.of("value", Map.of("@call", "localOnly")));

        assertDoesNotThrow(() -> guard.prepare(List.of(new A2UiMessage.CreateSurface("s1", OTHER), onSurface)));
        assertThat(invalidCode(() -> guard.prepare(List.of(new A2UiMessage.CreateSurface("s1", HOST), onSurface))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
        assertDoesNotThrow(() -> guard.prepare(List.of(
                new A2UiMessage.CreateSurface("s1", HOST), new A2UiMessage.DeleteSurface("s1"), onSurface)));
    }

    @Test
    void nestedCallOnASurfaceTheGuardHasNotSeenNeedsOneDeclaringCatalogThatAllowsIt() {
        assertDoesNotThrow(() -> emit(new A2UiMessage.CallRendererFunction(
                "s9", null, HOST, "notify", Map.of("value", Map.of("@call", "localOnly")))));
        assertThat(invalidCode(() -> emit(new A2UiMessage.CallRendererFunction(
                "s9", null, HOST, "notify", Map.of("value", Map.of("@call", "formatDate"))))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
    }

    @Test
    void templateCallsInAFormatStringRunInItsCatalog() {
        assertDoesNotThrow(() -> emit(notify(HOST, Map.of("message", formatString(
                "Hi ${/user/name}, ${peek(key:'mood')} at ${screenSize()} \\${localOnly()} #${@index()}")))));
        assertDoesNotThrow(() -> emit(notify(HOST, Map.of("message", formatString(
                "${peek(key:'${localOnly()}')}")))));
        assertThat(invalidCode(() -> emit(notify(HOST, Map.of("message", formatString(
                "Hi ${localOnly()}"))))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
        assertThat(invalidCode(() -> emit(notify(HOST, Map.of("message", formatString(
                "${peek(key:${localOnly()})}"))))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
    }

    @Test
    void topLevelFormatStringTemplateIsChecked() {
        assertThat(invalidCode(() -> emit(call(HOST, "formatString", Map.of("value", "${localOnly()}")))))
                .isEqualTo(A2UiErrorCode.INVALID_FUNCTION_CALL.code());
    }

    private List<A2UiMessage> emit(A2UiMessage.CallRendererFunction call) {
        return guard.prepare(List.of(call));
    }

    private static Map<String, Object> formatString(String value) {
        return Map.of("@call", "formatString", "catalogId", HOST, "args", Map.of("value", value));
    }

    private static A2UiMessage.CallRendererFunction notify(String catalogId, Map<String, Object> args) {
        return call(catalogId, "notify", args);
    }

    private static A2UiMessage.CallRendererFunction call(String catalogId, String name, Map<String, Object> args) {
        return new A2UiMessage.CallRendererFunction(null, null, catalogId, name, args);
    }

    private static String invalidCode(Executable emit) {
        return assertThrows(SurfaceExecutionException.class, emit).getErrorCode();
    }

    private static A2UiCatalogContribution catalog(String id, Map<String, Map<String, Object>> functions) {
        return new A2UiCatalogContribution() {
            @Override
            public String catalogId() {
                return id;
            }

            @Override
            public Map<String, Map<String, Object>> componentSchemas() {
                return Map.of("Note", Map.of("type", "object"));
            }

            @Override
            public Map<String, Map<String, Object>> functions() {
                return functions;
            }
        };
    }
}
