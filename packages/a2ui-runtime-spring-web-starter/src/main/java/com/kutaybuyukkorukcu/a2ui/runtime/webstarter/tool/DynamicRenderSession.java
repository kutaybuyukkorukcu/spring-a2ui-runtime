package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEventCollector;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.RenderA2UiArgumentCursor;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Per-run state for dynamic-mode tool calls. Bound on {@code ToolContext}, not ThreadLocal.
 *
 * @apiNote internal — not a host SPI; remains public until a major version.
 */
public final class DynamicRenderSession {

    private final String surfaceId;
    private final String catalogId;
    private final String userContent;
    private final String contextHints;
    private final A2UiSlotDeclaration slot;
    private final A2UiRuntimeEventCollector eventCollector;
    private volatile List<A2UiMessage> renderedMessages;
    private volatile PlannerHop plannerHop;
    private RenderA2UiArgumentCursor argumentCursor;
    private final Set<String> emittedComponentIds = new LinkedHashSet<>();
    private final List<Map<String, Object>> emittedComponentMaps = new ArrayList<>();
    private volatile boolean surfaceEnvelopeCommitted;
    private volatile boolean sawPartialRenderArgument;
    private volatile String completeRenderToolArguments;

    public DynamicRenderSession(
            String surfaceId,
            String catalogId,
            String userContent,
            String contextHints,
            A2UiRuntimeEventCollector eventCollector) {
        this(surfaceId, catalogId, userContent, contextHints, eventCollector, null);
    }

    public DynamicRenderSession(
            String surfaceId,
            String catalogId,
            String userContent,
            String contextHints,
            A2UiRuntimeEventCollector eventCollector,
            A2UiSlotDeclaration slot) {
        this.surfaceId = surfaceId;
        this.catalogId = catalogId;
        this.userContent = userContent;
        this.contextHints = contextHints;
        this.eventCollector = eventCollector == null ? A2UiRuntimeEventCollector.DISABLED : eventCollector;
        this.slot = slot;
    }

    String surfaceId() {
        return surfaceId;
    }

    String catalogId() {
        return catalogId;
    }

    String userContent() {
        return userContent;
    }

    String contextHints() {
        return contextHints;
    }

    A2UiSlotDeclaration slot() {
        return slot;
    }

    A2UiRuntimeEventCollector eventCollector() {
        return eventCollector;
    }

    public List<A2UiMessage> renderedMessages() {
        return renderedMessages;
    }

    void setRenderedMessages(List<A2UiMessage> renderedMessages) {
        this.renderedMessages = renderedMessages;
    }

    void clearRenderedMessages() {
        this.renderedMessages = null;
    }

    public boolean hasRenderedMessages() {
        return renderedMessages != null && !renderedMessages.isEmpty();
    }

    /**
     * Messages the runtime should still write after {@code generate} returns. Envelopes already sent
     * stay on the wire; what remains is {@code updateDataModel} when the document has data.
     */
    public List<A2UiMessage> messagesForPostGenerateEmit() {
        return PostGenerateMessages.select(renderedMessages, surfaceEnvelopeCommitted);
    }

    public boolean sawPartialRenderArgument() {
        return sawPartialRenderArgument;
    }

    public boolean isSurfaceEnvelopeCommitted() {
        return surfaceEnvelopeCommitted;
    }

    boolean hasEmittedComponentId(String id) {
        synchronized (emittedComponentIds) {
            return emittedComponentIds.contains(id);
        }
    }

    void markEmittedComponentId(String id) {
        synchronized (emittedComponentIds) {
            emittedComponentIds.add(id);
        }
    }

    List<Map<String, Object>> emittedComponentMaps() {
        synchronized (emittedComponentMaps) {
            return List.copyOf(emittedComponentMaps);
        }
    }

    void recordEmittedComponentMap(Map<String, Object> component) {
        synchronized (emittedComponentMaps) {
            emittedComponentMaps.add(Map.copyOf(component));
        }
    }

    void emitSurfaceEnvelope(A2UiMessage message) {
        surfaceEnvelopeCommitted = true;
        eventCollector.surfaceEnvelope(message);
    }

    void markDeltaPath() {
        sawPartialRenderArgument = true;
    }

    void setCompleteRenderToolArguments(String arguments) {
        completeRenderToolArguments = arguments;
    }

    String takeCompleteRenderToolArguments() {
        String arguments = completeRenderToolArguments;
        completeRenderToolArguments = null;
        return arguments;
    }

    RenderA2UiArgumentCursor argumentCursor(ObjectMapper objectMapper) {
        if (argumentCursor == null) {
            argumentCursor = new RenderA2UiArgumentCursor(objectMapper);
        }
        return argumentCursor;
    }

    void resetProgressiveState() {
        argumentCursor = null;
        synchronized (emittedComponentIds) {
            emittedComponentIds.clear();
        }
        synchronized (emittedComponentMaps) {
            emittedComponentMaps.clear();
        }
        surfaceEnvelopeCommitted = false;
        sawPartialRenderArgument = false;
        completeRenderToolArguments = null;
    }

    void attachPlanner(PlannerHop plannerHop) {
        this.plannerHop = plannerHop;
    }

    PlannerHop plannerHop() {
        return plannerHop;
    }
}