package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage.ComponentDefinition;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.A2UiDynamicAssemblyService;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface.RenderA2UiArgumentCursor;

import java.util.List;
import java.util.Map;

/**
 * Applies argument deltas to a {@link DynamicRenderSession}, validating each closed component before emit.
 */
final class RenderA2UiProgressiveReader {

    private final DynamicRenderSession session;
    private final A2UiDynamicAssemblyService assemblyService;
    private final RenderA2UiArgumentCursor cursor;

    RenderA2UiProgressiveReader(
            DynamicRenderSession session,
            A2UiDynamicAssemblyService assemblyService,
            ObjectMapper objectMapper) {
        this.session = session;
        this.assemblyService = assemblyService;
        this.cursor = session.argumentCursor(objectMapper);
    }

    void notePartialDelta() {
        session.markDeltaPath();
    }

    void appendFragment(String fragment) {
        for (Map<String, Object> closed : cursor.appendFragment(fragment)) {
            emitAcceptedComponent(closed);
        }
    }

    void replaceWithComplete(String completeArguments) {
        for (Map<String, Object> closed : cursor.replaceWithComplete(completeArguments)) {
            emitAcceptedComponent(closed);
        }
    }

    String bufferedArguments() {
        return cursor.text();
    }

    private void emitAcceptedComponent(Map<String, Object> component) {
        Object id = component.get("id");
        if (id instanceof String idValue && session.hasEmittedComponentId(idValue)) {
            return;
        }
        ComponentDefinition definition = assemblyService.validateSingleComponent(
                component, session.catalogId(), session.surfaceId(), session.emittedComponentMaps(), session.slot());
        if (definition.id() != null && session.hasEmittedComponentId(definition.id())) {
            return;
        }
        if (!session.isSurfaceEnvelopeCommitted()) {
            session.emitSurfaceEnvelope(new A2UiMessage.CreateSurface(session.surfaceId(), session.catalogId()));
        }
        session.emitSurfaceEnvelope(new A2UiMessage.UpdateComponents(session.surfaceId(), List.of(definition)));
        if (definition.id() != null) {
            session.markEmittedComponentId(definition.id());
        }
        session.recordEmittedComponentMap(component);
    }
}