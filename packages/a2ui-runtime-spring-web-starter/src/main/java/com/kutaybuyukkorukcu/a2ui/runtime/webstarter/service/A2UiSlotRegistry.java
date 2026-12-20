package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Host-registered page slots, keyed by declaration id.
 */
public final class A2UiSlotRegistry {

    private final Map<String, A2UiSlotDeclaration> slotsById;

    public A2UiSlotRegistry(List<A2UiSlotDeclaration> declarations) {
        Map<String, A2UiSlotDeclaration> slots = new LinkedHashMap<>();
        if (declarations != null) {
            for (A2UiSlotDeclaration declaration : declarations) {
                if (declaration == null || declaration.id() == null) {
                    throw new IllegalStateException("A2UiSlotDeclaration id is required");
                }
                A2UiSlotDeclaration previous = slots.putIfAbsent(declaration.id(), declaration);
                if (previous != null) {
                    throw new IllegalStateException("Duplicate A2UiSlotDeclaration id: " + declaration.id());
                }
            }
        }
        this.slotsById = Map.copyOf(slots);
    }

    public static A2UiSlotRegistry empty() {
        return new A2UiSlotRegistry(List.of());
    }

    public Optional<A2UiSlotDeclaration> find(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(slotsById.get(id.trim()));
    }
}
