package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class A2UiSlotResolverTest {

    private final A2UiSlotResolver resolver = new A2UiSlotResolver(
            new A2UiSlotRegistry(List.of(new A2UiSlotDeclaration(
                    "kpi-card", List.of("Column", "Text"), "card", Map.of("caseId", "C-1"), null))),
            A2UiCatalogRegistry.shared());

    @Test
    void requestWithoutSlotPassesThrough() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest("show a card", null, null);
        assertThat(resolver.resolve(request, A2UiCatalogIds.BASIC_V1)).isSameAs(request);
    }

    @Test
    void slotIdLoadsTheRegisteredDeclaration() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "show a card", null, null, "kpi-card", null);

        A2UiSurfaceRequest resolved = resolver.resolve(request, A2UiCatalogIds.BASIC_V1);

        assertThat(resolved.slot().id()).isEqualTo("kpi-card");
        assertThat(resolved.slot().allowedComponents()).containsExactly("Column", "Text");
        assertThat(resolved.slot().data()).containsEntry("caseId", "C-1");
    }

    @Test
    void unknownSlotIdFailsFast() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "show a card", null, null, "missing", null);

        assertThatThrownBy(() -> resolver.resolve(request, A2UiCatalogIds.BASIC_V1))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.TRANSFORM_FAILED);
    }

    @Test
    void allowedTypeOutsideTheCatalogFailsFast() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "show a card",
                null,
                null,
                null,
                new A2UiSlotDeclaration("kpi-card", List.of("NotAType"), null, Map.of(), null));

        assertThatThrownBy(() -> resolver.resolve(request, A2UiCatalogIds.BASIC_V1))
                .isInstanceOf(SurfaceExecutionException.class)
                .hasMessageContaining("NotAType");
    }
}
