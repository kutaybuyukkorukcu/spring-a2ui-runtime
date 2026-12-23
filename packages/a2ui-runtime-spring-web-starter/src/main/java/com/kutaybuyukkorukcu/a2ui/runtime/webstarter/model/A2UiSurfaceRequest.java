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
        /**
         * Deprecated v0.9.1 fallback. Prefer sibling {@code metadata.a2uiRendererCapabilities}.
         */
        @Deprecated
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("a2uiClientCapabilities") ClientCapabilities a2uiClientCapabilities,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("metadata") Map<String, Object> metadata,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("slotId") String slotId,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @JsonProperty("slot") A2UiSlotDeclaration slot
) {
    public A2UiSurfaceRequest(String content, Context context, ClientCapabilities a2uiClientCapabilities) {
        this(content, context, a2uiClientCapabilities, null, null, null);
    }

    public A2UiSurfaceRequest(
            String content,
            Context context,
            ClientCapabilities a2uiClientCapabilities,
            Map<String, Object> metadata) {
        this(content, context, a2uiClientCapabilities, metadata, null, null);
    }

    public A2UiSurfaceRequest(
            String content,
            Context context,
            ClientCapabilities a2uiClientCapabilities,
            String slotId,
            A2UiSlotDeclaration slot) {
        this(content, context, a2uiClientCapabilities, null, slotId, slot);
    }

    public A2UiSurfaceRequest withSlot(A2UiSlotDeclaration resolved) {
        return new A2UiSurfaceRequest(content, context, a2uiClientCapabilities, metadata, slotId, resolved);
    }

    public A2UiSurfaceRequest withContext(Context context) {
        return new A2UiSurfaceRequest(content, context, a2uiClientCapabilities, metadata, slotId, slot);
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
