package com.kutaybuyukkorukcu.a2ui.runtime.slot;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Host declaration of a page slot: identity, allowed catalog subset, optional
 * size/shape hint, data to bind, and optional template id. Placement and
 * rendering stay with the host. This type is a compose constraint, not a
 * transport and not a wrapper around the surface.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record A2UiSlotDeclaration(
        @JsonProperty("id") String id,
        @JsonProperty("allowedComponents") List<String> allowedComponents,
        @JsonProperty("shape") String shape,
        @JsonProperty("data") Map<String, Object> data,
        @JsonProperty("templateId") String templateId
) {
    public A2UiSlotDeclaration {
        allowedComponents = copyAllowed(allowedComponents);
        data = copyData(data);
        shape = blankToNull(shape);
        templateId = blankToNull(templateId);
        id = blankToNull(id);
    }

    public Set<String> allowedComponentSet() {
        return allowedComponents == null ? Set.of() : Set.copyOf(allowedComponents);
    }

    public boolean hasData() {
        return data != null && !data.isEmpty();
    }

    public A2UiSlotDeclaration overlay(A2UiSlotDeclaration inline) {
        if (inline == null) {
            return this;
        }
        String nextId = inline.id() != null ? inline.id() : id;
        List<String> nextAllowed = inline.allowedComponents() != null && !inline.allowedComponents().isEmpty()
                ? inline.allowedComponents()
                : allowedComponents;
        String nextShape = inline.shape() != null ? inline.shape() : shape;
        Map<String, Object> nextData = inline.hasData() ? inline.data() : data;
        String nextTemplate = inline.templateId() != null ? inline.templateId() : templateId;
        return new A2UiSlotDeclaration(nextId, nextAllowed, nextShape, nextData, nextTemplate);
    }

    private static List<String> copyAllowed(List<String> allowedComponents) {
        if (allowedComponents == null) {
            return List.of();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String type : allowedComponents) {
            if (type != null && !type.isBlank()) {
                unique.add(type.trim());
            }
        }
        return List.copyOf(unique);
    }

    private static Map<String, Object> copyData(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return Map.of();
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : data.entrySet()) {
            if (entry.getKey() != null) {
                copy.put(entry.getKey(), entry.getValue());
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
