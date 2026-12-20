package com.kutaybuyukkorukcu.a2ui.runtime.slot;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class A2UiSlotDeclarationTest {

    @Test
    void dropsBlankComponentNamesAndKeepsOrder() {
        A2UiSlotDeclaration slot = new A2UiSlotDeclaration(
                " kpi-card ",
                List.of(" Text ", "", "Column", "Text"),
                " card ",
                Map.of("caseId", "C-9"),
                " ");

        assertThat(slot.id()).isEqualTo("kpi-card");
        assertThat(slot.allowedComponents()).containsExactly("Text", "Column");
        assertThat(slot.shape()).isEqualTo("card");
        assertThat(slot.data()).containsEntry("caseId", "C-9");
        assertThat(slot.templateId()).isNull();
    }

    @Test
    void overlayLetsInlineFieldsWin() {
        A2UiSlotDeclaration registered = new A2UiSlotDeclaration(
                "kpi-card", List.of("Text"), "card", Map.of("caseId", "old"), "text-card");
        A2UiSlotDeclaration inline = new A2UiSlotDeclaration(
                "kpi-card", List.of("Column", "Text"), null, Map.of("caseId", "C-9"), null);

        A2UiSlotDeclaration merged = registered.overlay(inline);

        assertThat(merged.allowedComponents()).containsExactly("Column", "Text");
        assertThat(merged.shape()).isEqualTo("card");
        assertThat(merged.data()).containsEntry("caseId", "C-9");
        assertThat(merged.templateId()).isEqualTo("text-card");
    }
}
