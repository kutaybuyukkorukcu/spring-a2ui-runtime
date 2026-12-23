package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class A2UiFactsHopTest {

    @Test
    void factsAppendToExistingInstructions() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "Show stock",
                new A2UiSurfaceRequest.Context("inventory", List.of("Text"), "Keep it short."),
                null);

        A2UiSurfaceRequest enriched = A2UiFactsHop.withInstructions(
                request, "World facts:\nlookupStock: sku=A1 qty=4");

        assertThat(enriched.context().intent()).isEqualTo("inventory");
        assertThat(enriched.context().preferredComponents()).containsExactly("Text");
        assertThat(enriched.context().instructions())
                .isEqualTo("Keep it short.\nWorld facts:\nlookupStock: sku=A1 qty=4");
        assertThat(enriched.content()).isEqualTo("Show stock");
    }

    @Test
    void factsHopKeepsRendererCapabilitiesMetadata() {
        Map<String, Object> metadata = Map.of(
                "a2uiRendererCapabilities",
                Map.of("1.0", Map.of("supportedCatalogIds", List.of("https://example.com/catalog"))));
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "Show stock",
                new A2UiSurfaceRequest.Context("inventory", List.of("Text"), "Keep it short."),
                null,
                metadata);

        A2UiSurfaceRequest enriched = A2UiFactsHop.withInstructions(
                request, "World facts:\nlookupStock: sku=A1 qty=4");

        assertThat(enriched.metadata()).isEqualTo(metadata);
        assertThat(enriched.context().instructions())
                .isEqualTo("Keep it short.\nWorld facts:\nlookupStock: sku=A1 qty=4");
    }

    @Test
    void factsHopKeepsTheResolvedSlot() {
        A2UiSlotDeclaration slot = new A2UiSlotDeclaration(
                "kpi-card", List.of("Column", "Text"), "card", Map.of("caseId", "C-9"), null);
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "Show stock",
                new A2UiSurfaceRequest.Context("inventory", List.of("Text"), "Keep it short."),
                null,
                null,
                "kpi-card",
                slot);

        A2UiSurfaceRequest enriched = A2UiFactsHop.withInstructions(
                request, "World facts:\nlookupStock: sku=A1 qty=4");

        assertThat(enriched.slotId()).isEqualTo("kpi-card");
        assertThat(enriched.slot()).isEqualTo(slot);
        assertThat(enriched.context().instructions())
                .isEqualTo("Keep it short.\nWorld facts:\nlookupStock: sku=A1 qty=4");
    }
}
