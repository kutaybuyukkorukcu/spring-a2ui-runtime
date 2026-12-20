package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import java.util.List;
import java.util.Map;

@JsonIgnoreProperties(ignoreUnknown = true)
public record A2UiSurfaceRequest(
        @JsonProperty("content") String content,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("context") Context context,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("a2uiClientCapabilities") ClientCapabilities a2uiClientCapabilities,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("slotId") String slotId,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("slot") A2UiSlotDeclaration slot
) {
    public A2UiSurfaceRequest(String content, Context context, ClientCapabilities a2uiClientCapabilities) {
        this(content, context, a2uiClientCapabilities, null, null);
    }

    public A2UiSurfaceRequest withSlot(A2UiSlotDeclaration resolved) {
        return new A2UiSurfaceRequest(content, context, a2uiClientCapabilities, slotId, resolved);
    }

    public record Context(
            @JsonProperty("intent") String intent,
            @JsonProperty("preferredComponents") List<String> preferredComponents,
            @JsonProperty("instructions") String instructions
    ) {}

    public record ClientCapabilities(
            @JsonProperty("supportedCatalogIds") List<String> supportedCatalogIds,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            @JsonProperty("inlineCatalogs") List<Map<String, Object>> inlineCatalogs
    ) {
        public ClientCapabilities(List<String> supportedCatalogIds) {
            this(supportedCatalogIds, null);
        }
    }
}
