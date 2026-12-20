package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt;

import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;

public record A2UiPromptContext(
        String content,
        String contextHints,
        String catalogId,
        java.util.List<String> supportedCatalogIds,
        A2UiSlotDeclaration slot
) {
    public A2UiPromptContext(
            String content,
            String contextHints,
            String catalogId,
            java.util.List<String> supportedCatalogIds) {
        this(content, contextHints, catalogId, supportedCatalogIds, null);
    }
}
