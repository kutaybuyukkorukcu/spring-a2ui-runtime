package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.policy;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage.ComponentDefinition;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiRuntimeMetrics;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Request-scoped slot checks and data bind. Catalog validation still runs first.
 */
public final class A2UiSlotConstraints {

    private A2UiSlotConstraints() {}

    public static void rejectDisallowed(
            List<A2UiMessage> messages,
            A2UiSlotDeclaration slot,
            A2UiRuntimeMetrics metrics) {
        if (slot == null || messages == null) {
            return;
        }
        Set<String> allowed = slot.allowedComponentSet();
        for (A2UiMessage message : messages) {
            if (message instanceof A2UiMessage.UpdateComponents update) {
                for (ComponentDefinition component : update.components()) {
                    rejectIfDisallowed(component, allowed, slot.id(), metrics);
                }
            }
        }
    }

    public static void rejectDisallowed(
            ComponentDefinition component,
            A2UiSlotDeclaration slot,
            A2UiRuntimeMetrics metrics) {
        if (slot == null) {
            return;
        }
        rejectIfDisallowed(component, slot.allowedComponentSet(), slot.id(), metrics);
    }

    public static List<A2UiMessage> bindData(
            List<A2UiMessage> messages,
            String surfaceId,
            A2UiSlotDeclaration slot) {
        if (slot == null || !slot.hasData() || messages == null) {
            return messages;
        }
        List<A2UiMessage> bound = new ArrayList<>(messages.size() + 1);
        Map<String, Object> merged = new LinkedHashMap<>();
        boolean replaced = false;
        for (A2UiMessage message : messages) {
            if (message instanceof A2UiMessage.UpdateDataModel update) {
                merged.putAll(asObjectMap(update.value()));
                merged.putAll(slot.data());
                bound.add(new A2UiMessage.UpdateDataModel(surfaceId, "/", merged));
                replaced = true;
            } else {
                bound.add(message);
            }
        }
        if (!replaced) {
            bound.add(new A2UiMessage.UpdateDataModel(surfaceId, "/", new LinkedHashMap<>(slot.data())));
        }
        return List.copyOf(bound);
    }

    public static String promptBlock(A2UiSlotDeclaration slot) {
        if (slot == null) {
            return null;
        }
        StringBuilder block = new StringBuilder();
        block.append("Slot: ").append(slot.id()).append(". ");
        block.append("Allowed components: ")
                .append(String.join(", ", slot.allowedComponents()))
                .append(". ");
        block.append("Do not emit component types outside that set. ");
        if (slot.shape() != null) {
            block.append("Shape hint: ").append(slot.shape()).append(". ");
        }
        if (slot.templateId() != null) {
            block.append("Template hint: ").append(slot.templateId()).append(". ");
        }
        if (slot.hasData()) {
            block.append("Host data keys to bind: ")
                    .append(String.join(", ", slot.data().keySet()))
                    .append('.');
        }
        return block.toString().trim();
    }

    private static void rejectIfDisallowed(
            ComponentDefinition component,
            Set<String> allowed,
            String slotId,
            A2UiRuntimeMetrics metrics) {
        if (component == null) {
            return;
        }
        String type = component.componentType();
        if (type != null && !allowed.contains(type)) {
            if (metrics != null) {
                metrics.recordPolicyRejected("component");
            }
            throw new SurfaceExecutionException(
                    "Component type not allowed: " + type,
                    SurfaceErrorCodes.COMPONENT_NOT_ALLOWED,
                    Map.of("componentType", type, "slotId", slotId == null ? "" : slotId));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObjectMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                copy.put(String.valueOf(entry.getKey()), entry.getValue());
            }
            return copy;
        }
        return new LinkedHashMap<>();
    }
}
