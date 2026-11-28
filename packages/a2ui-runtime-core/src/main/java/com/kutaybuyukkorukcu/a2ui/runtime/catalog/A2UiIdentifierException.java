package com.kutaybuyukkorukcu.a2ui.runtime.catalog;

/**
 * A catalog name or component id is not a UAX #31 identifier.
 * Callers that build a surface turn this into {@code INVALID_COMPONENT_ID}.
 */
public final class A2UiIdentifierException extends IllegalArgumentException {

    public A2UiIdentifierException(String message) {
        super(message);
    }
}
