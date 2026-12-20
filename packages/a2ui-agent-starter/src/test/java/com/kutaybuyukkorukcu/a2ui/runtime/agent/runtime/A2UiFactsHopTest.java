package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import java.util.List;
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
}
