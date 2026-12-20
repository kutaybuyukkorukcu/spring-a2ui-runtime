package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.surface;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiDiagnostic;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage.ComponentDefinition;
import com.kutaybuyukkorukcu.a2ui.runtime.surface.A2UiDynamicComponentNormalizer;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionAllowList;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.policy.A2UiSurfacePolicy;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiAction;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class A2UiDynamicAssemblyServiceTest {

    private final A2UiMessageValidator validator = new A2UiMessageValidator();
    private final A2UiDynamicAssemblyService assemblyService =
            new A2UiDynamicAssemblyService(new A2UiDynamicComponentNormalizer(), validator);

    @Test
    void validateSingleComponentRejectsUnknownTypeWithCatalogDiagnostic() {
        Map<String, Object> component = Map.of("id", "root", "component", "NotARealComponent", "text", "bad");

        assertThatThrownBy(() -> assemblyService.validateSingleComponent(
                        component, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
    }

    @Test
    void shouldAssembleGoldenV091Sequence() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                        Map.of("id", "title", "component", "Text", "text", "Hello", "variant", "body")),
                Map.of("heading", "Hello"));

        List<A2UiMessage> messages = assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main");

        assertThat(messages).hasSize(3);
        assertThat(messages.get(0)).isInstanceOf(A2UiMessage.CreateSurface.class);
        assertThat(messages.get(1)).isInstanceOf(A2UiMessage.UpdateComponents.class);
        assertThat(messages.get(2)).isInstanceOf(A2UiMessage.UpdateDataModel.class);

        A2UiMessage.CreateSurface create = (A2UiMessage.CreateSurface) messages.get(0);
        assertThat(create.catalogId()).isEqualTo(A2UiCatalogIds.BASIC_V1);

        A2UiMessage.UpdateComponents update = (A2UiMessage.UpdateComponents) messages.get(1);
        assertThat(update.components().get(1).componentProperties().get("text")).isEqualTo("Hello");

        A2UiMessage.UpdateDataModel dataModelUpdate = (A2UiMessage.UpdateDataModel) messages.get(2);
        assertThat(dataModelUpdate.value()).isEqualTo(Map.of("heading", "Hello"));
        assertThat(validator.validate(messages)).isEmpty();
    }

    @Test
    void shouldOmitDataModelUpdateWhenDataEmpty() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                        Map.of("id", "title", "component", "Text", "text", "Hello")),
                Map.of());

        List<A2UiMessage> messages = assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main");
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0)).isInstanceOf(A2UiMessage.CreateSurface.class);
        assertThat(messages.get(1)).isInstanceOf(A2UiMessage.UpdateComponents.class);
    }

    @Test
    void shouldRejectComponentIdTheRendererRejects() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of("id", "root", "component", "Column", "children", List.of("user-card")),
                        Map.of("id", "user-card", "component", "Text", "text", "Hello")),
                Map.of());

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .satisfies(ex -> {
                    SurfaceExecutionException failure = (SurfaceExecutionException) ex;
                    assertThat(failure.getErrorCode()).isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
                    assertThat(failure.getDetails()).isInstanceOf(List.class);
                    @SuppressWarnings("unchecked")
                    List<A2UiDiagnostic> diagnostics = (List<A2UiDiagnostic>) failure.getDetails();
                    assertThat(diagnostics).singleElement().satisfies(diagnostic -> {
                        assertThat(diagnostic.code()).isEqualTo("INVALID_COMPONENT_ID");
                        assertThat(diagnostic.message()).contains("user-card");
                    });
                });
    }

    @Test
    void shouldRejectNonRootRootId() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "title",
                List.of(Map.of("id", "title", "component", "Text", "text", "Hello")),
                null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.TRANSFORM_FAILED);
    }

    @Test
    void shouldTreatDanglingChildIdAsValidationFailure() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(Map.of(
                        "id", "root",
                        "component", "Button",
                        "child", "submitText",
                        "action", "submit")),
                null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .satisfies(ex -> {
                    SurfaceExecutionException failure = (SurfaceExecutionException) ex;
                    assertThat(failure.getErrorCode()).isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
                    assertThat(failure.getMessage()).contains("Unknown child component id: submitText");
                    assertThat(failure.getDetails()).isInstanceOf(List.class);
                    @SuppressWarnings("unchecked")
                    List<A2UiDiagnostic> diagnostics = (List<A2UiDiagnostic>) failure.getDetails();
                    assertThat(diagnostics)
                            .singleElement()
                            .extracting(A2UiDiagnostic::message)
                            .isEqualTo("Unknown child component id: submitText");
                });
    }

    @Test
    void shouldRejectCheckBoxMissingValue() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(Map.of("id", "root", "component", "CheckBox", "label", "Notify me")),
                null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
    }

    @Test
    void shouldRejectTextFieldWithLabelOnly() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(Map.of("id", "root", "component", "TextField", "label", "Notes")),
                null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .satisfies(ex -> {
                    SurfaceExecutionException failure = (SurfaceExecutionException) ex;
                    assertThat(failure.getErrorCode()).isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
                    assertThat(failure.getDetails()).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                            .anyMatch(item -> item instanceof A2UiDiagnostic diagnostic
                                    && "MISSING_REQUIRED_PROP".equals(diagnostic.code()));
                });
    }

    @Test
    void shouldRejectBareChecksAndAcceptAtChecks() {
        Map<String, Object> check = Map.of(
                "condition", Map.of("@call", "required", "args", Map.of("value", Map.of("@path", "/notes"))),
                "message", "Notes are required");
        RenderA2UiArgs bare = textField(Map.of("checks", List.of(check)));
        assertThatThrownBy(() -> assemblyService.assemble(bare, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);

        RenderA2UiArgs prefixed = textField(Map.of("@checks", List.of(check)));
        List<A2UiMessage> messages = assemblyService.assemble(prefixed, A2UiCatalogIds.BASIC_V1, "main");
        A2UiMessage.UpdateComponents update = (A2UiMessage.UpdateComponents) messages.get(1);
        assertThat(update.components().get(0).componentProperties()).containsKey("@checks");
        assertThat(update.components().get(0).componentProperties()).doesNotContainKey("checks");
    }

    @Test
    void shouldCoerceActionStringToEventObject() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of(
                                "id", "root",
                                "component", "Button",
                                "child", "label",
                                "action", "submit",
                                "variant", "primary"),
                        Map.of("id", "label", "component", "Text", "text", "Go")),
                null);

        List<A2UiMessage> messages = assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main");
        A2UiMessage.UpdateComponents update = (A2UiMessage.UpdateComponents) messages.get(1);
        ComponentDefinition button = update.components().get(0);
        assertThat(button.componentProperties().get("action"))
                .isEqualTo(Map.of("event", Map.of("name", "submit")));
    }

    @Test
    void shouldRejectUnknownActionWhenAllowListNonEmpty() {
        A2UiActionAllowList allowList = A2UiActionAllowList.fromHandlers(List.of(new NamedHandler(Set.of("save"))));
        A2UiDynamicAssemblyService restricted = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(), validator, new com.fasterxml.jackson.databind.ObjectMapper(), allowList);
        RenderA2UiArgs args = submitButtonArgs();

        assertThatThrownBy(() -> restricted.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.UNKNOWN_ACTION);
    }

    @Test
    void shouldAssembleWhenAllowListContainsActionName() {
        A2UiActionAllowList allowList = A2UiActionAllowList.fromHandlers(List.of(new NamedHandler(Set.of("submit"))));
        A2UiDynamicAssemblyService restricted = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(), validator, new com.fasterxml.jackson.databind.ObjectMapper(), allowList);

        List<A2UiMessage> messages = restricted.assemble(submitButtonArgs(), A2UiCatalogIds.BASIC_V1, "main");

        assertThat(messages).hasSize(2);
        A2UiMessage.UpdateComponents update = (A2UiMessage.UpdateComponents) messages.get(1);
        assertThat(update.components().get(0).componentProperties().get("action"))
                .isEqualTo(Map.of("event", Map.of("name", "submit")));
    }

    @Test
    void shouldRejectHiddenButtonAfterCatalogValidation() {
        A2UiSurfacePolicy hideButton = () -> Set.of("Button");
        A2UiDynamicAssemblyService restricted = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(),
                validator,
                new com.fasterxml.jackson.databind.ObjectMapper(),
                A2UiActionAllowList.empty(),
                hideButton);

        assertThatThrownBy(() -> restricted.assemble(submitButtonArgs(), A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.COMPONENT_NOT_ALLOWED);
    }

    @Test
    void shouldAssembleWhenHiddenComponentTypesEmpty() {
        A2UiDynamicAssemblyService restricted = new A2UiDynamicAssemblyService(
                new A2UiDynamicComponentNormalizer(),
                validator,
                new com.fasterxml.jackson.databind.ObjectMapper(),
                A2UiActionAllowList.empty(),
                A2UiSurfacePolicy.none());

        List<A2UiMessage> messages = restricted.assemble(submitButtonArgs(), A2UiCatalogIds.BASIC_V1, "main");

        assertThat(messages).hasSize(2);
    }

    @Test
    void slotRejectsCatalogValidTypeOutsideTheAllowedSubset() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                        Map.of("id", "title", "component", "Text", "text", "KPI", "variant", "body")),
                Map.of("metric", "42"));
        A2UiSlotDeclaration slot = new A2UiSlotDeclaration(
                "kpi-card", List.of("Text"), null, Map.of(), null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main", slot))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.COMPONENT_NOT_ALLOWED);
    }

    @Test
    void slotDataBindsOverPlannerData() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                        Map.of("id", "title", "component", "Text", "text", "KPI", "variant", "body")),
                Map.of("metric", "42"));
        A2UiSlotDeclaration slot = new A2UiSlotDeclaration(
                "kpi-card", List.of("Column", "Text"), "card", Map.of("caseId", "C-9"), null);

        List<A2UiMessage> messages = assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main", slot);

        A2UiMessage.UpdateDataModel data = (A2UiMessage.UpdateDataModel) messages.getLast();
        assertThat(data.value()).isEqualTo(Map.of("metric", "42", "caseId", "C-9"));
    }

    @Test
    void shouldRejectBlankComponentIdInsteadOfDropping() {
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of("id", "root", "component", "Column", "children", List.of("title"), "justify", "start"),
                        Map.of("id", "  ", "component", "Text", "text", "Hello")),
                null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.TRANSFORM_FAILED);
    }

    @Test
    void shouldRejectNullComponentInsteadOfDropping() {
        java.util.ArrayList<Map<String, Object>> components = new java.util.ArrayList<>();
        components.add(Map.of("id", "root", "component", "Text", "text", "Hello"));
        components.add(null);
        RenderA2UiArgs args = new RenderA2UiArgs("planner-surface", "root", components, null);

        assertThatThrownBy(() -> assemblyService.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .hasMessageContaining("must not be null");
    }

    @Test
    void shouldRejectHostTypeUnderBasicCatalog() {
        String hostCatalog = "https://example.com/catalogs/host/1.0";
        A2UiMessageValidator hostAwareValidator = new A2UiMessageValidator(
                A2UiCatalogRegistry.withContributions(
                        A2UiCatalogRegistry.shared(),
                        List.of(new A2UiCatalogContribution() {
                            @Override
                            public String catalogId() {
                                return hostCatalog;
                            }

                            @Override
                            public Map<String, Map<String, Object>> componentSchemas() {
                                return Map.of("StatusBadge", Map.of(
                                        "type", "object",
                                        "additionalProperties", false,
                                        "required", List.of("text"),
                                        "properties", Map.of("text", Map.of("type", "string"))));
                            }
                        })));
        A2UiDynamicAssemblyService hostAwareAssembly =
                new A2UiDynamicAssemblyService(new A2UiDynamicComponentNormalizer(), hostAwareValidator);
        RenderA2UiArgs args = new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(Map.of("id", "root", "component", "StatusBadge", "text", "Approved")),
                null);

        assertThatThrownBy(() -> hostAwareAssembly.assemble(args, A2UiCatalogIds.BASIC_V1, "main"))
                .isInstanceOf(SurfaceExecutionException.class)
                .extracting(ex -> ((SurfaceExecutionException) ex).getErrorCode())
                .isEqualTo(SurfaceErrorCodes.A2UI_VALIDATION_FAILED);
    }

    private static RenderA2UiArgs textField(Map<String, Object> extra) {
        Map<String, Object> component = new LinkedHashMap<>();
        component.put("id", "root");
        component.put("component", "TextField");
        component.put("label", "Notes");
        component.put("value", Map.of("@path", "/notes"));
        component.putAll(extra);
        return new RenderA2UiArgs("planner-surface", "root", List.of(component), null);
    }

    private static RenderA2UiArgs submitButtonArgs() {
        return new RenderA2UiArgs(
                "planner-surface",
                "root",
                List.of(
                        Map.of(
                                "id", "root",
                                "component", "Button",
                                "child", "label",
                                "action", "submit",
                                "variant", "primary"),
                        Map.of("id", "label", "component", "Text", "text", "Go")),
                null);
    }

    private static final class NamedHandler implements A2UiActionHandler {
        private final Set<String> names;

        private NamedHandler(Set<String> names) {
            this.names = names;
        }

        @Override
        public Set<com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiEventName> eventNames() {
            return names.stream().map(com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiEventName::new).collect(java.util.stream.Collectors.toUnmodifiableSet());
        }

        @Override
        public boolean supports(A2UiAction userAction) {
            return false;
        }

        @Override
        public List<A2UiMessage> handle(A2UiAction userAction, String requestId) {
            return List.of();
        }
    }
}
