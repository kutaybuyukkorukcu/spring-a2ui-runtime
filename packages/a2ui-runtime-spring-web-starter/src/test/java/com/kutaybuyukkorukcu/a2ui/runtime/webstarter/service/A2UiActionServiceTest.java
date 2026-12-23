package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogContribution;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogRegistry;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiDiagnostic;
import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiValidationContext;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.*;
import com.kutaybuyukkorukcu.a2ui.runtime.validation.A2UiMessageValidator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.policy.A2UiActionPolicy;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.policy.A2UiSurfacePolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.*;

class A2UiActionServiceTest {

    private A2UiActionHandler handler;
    private A2UiRuntimeMetrics metrics;
    private A2UiMessageValidator validator;
    private A2UiActionService service;

    @BeforeEach
    void setUp() {
        handler = mock(A2UiActionHandler.class);
        metrics = mock(A2UiRuntimeMetrics.class);
        validator = mock(A2UiMessageValidator.class);
        service = new A2UiActionService(List.of(handler), metrics, validator);
    }

    @Test
    void shouldHandleUserAction() {
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> responseMessages = List.of(new A2UiMessage.CreateSurface("main", "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"));

        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(responseMessages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());

        A2UiIngressResult result = service.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.messages()).hasSize(1);
        verify(validator).validate(
                responseMessages,
                A2UiValidationContext.forVersionAndCatalog(A2UiProtocol.SUPPORTED_VERSION, A2UiCatalogIds.BASIC_V1));
    }

    @Test
    void shouldValidateAcksAgainstCatalogFromCreateSurface() {
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        String hostCatalog = "https://example.com/catalogs/host/1.0";
        List<A2UiMessage> responseMessages = List.of(new A2UiMessage.CreateSurface("main", hostCatalog));

        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(responseMessages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());

        service.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);

        verify(validator).validate(
                responseMessages,
                A2UiValidationContext.forVersionAndCatalog(A2UiProtocol.SUPPORTED_VERSION, hostCatalog));
    }

    @Test
    void shouldThrowOnNullEvent() {
        assertThatThrownBy(() -> service.handleClientEvent(null, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class);
    }

    @Test
    void shouldThrowOnMissingUserAction() {
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(null, new A2UiClientError("ERR", "main", null, "test error", null));
        A2UiIngressResult result = service.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.messages()).isEmpty();
        verify(handler, never()).handle(any(), any(), nullable(A2UiRendererDataModel.class));
    }

    @Test
    void shouldThrowWhenNoHandlerFound() {
        A2UiAction userAction = new A2UiAction("unknown", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);

        when(handler.supports(userAction)).thenReturn(false);

        assertThatThrownBy(() -> service.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class)
                .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                .isEqualTo(A2UiActionErrorCodes.ACTION_NOT_HANDLED);
    }

    @Test
    void shouldRejectUnknownActionBeforeSupportsWhenAllowListNonEmpty() {
        A2UiAction userAction = new A2UiAction("unknown", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        when(handler.eventNames()).thenReturn(Set.of(new A2UiEventName("submit")));
        when(handler.supports(userAction)).thenReturn(true);
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler),
                metrics,
                validator,
                A2UiActionAllowList.fromHandlers(List.of(handler)));

        assertThatThrownBy(() -> restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class)
                .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                .isEqualTo(A2UiActionErrorCodes.UNKNOWN_ACTION);
        verify(handler, never()).supports(any());
        verify(handler, never()).handle(any(), any(), nullable(A2UiRendererDataModel.class));
    }

    @Test
    void shouldHandleDeclaredActionWhenAllowListContainsName() {
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> responseMessages = List.of(
                new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1));
        when(handler.eventNames()).thenReturn(Set.of(new A2UiEventName("submit")));
        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(responseMessages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler),
                metrics,
                validator,
                A2UiActionAllowList.fromHandlers(List.of(handler)));

        A2UiIngressResult result = restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.messages()).hasSize(1);
    }

    @Test
    void shouldRejectUndeclaredNameEvenWhenAnotherHandlerWouldSupportIt() {
        A2UiAction userAction = new A2UiAction("legacy", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        A2UiActionHandler named = mock(A2UiActionHandler.class);
        A2UiActionHandler legacy = mock(A2UiActionHandler.class);
        when(named.eventNames()).thenReturn(Set.of(new A2UiEventName("submit")));
        when(legacy.eventNames()).thenReturn(Set.of());
        when(legacy.supports(userAction)).thenReturn(true);
        A2UiActionService restricted = new A2UiActionService(
                List.of(named, legacy),
                metrics,
                validator,
                A2UiActionAllowList.fromHandlers(List.of(named, legacy)));

        assertThatThrownBy(() -> restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class)
                .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                .isEqualTo(A2UiActionErrorCodes.UNKNOWN_ACTION);
        verify(legacy, never()).supports(any());
        verify(legacy, never()).handle(any(), any(), nullable(A2UiRendererDataModel.class));
    }

    @Test
    void shouldThrowWhenHandlerReturnsInvalidMessages() {
        A2UiAction userAction = new A2UiAction("click", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> messages = List.of(new A2UiMessage.CreateSurface("main", "https://a2ui.org/specification/v1_0/catalogs/basic/catalog.json"));

        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(messages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of(mock(A2UiDiagnostic.class)));

        assertThatThrownBy(() -> service.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class);
    }

    @Test
    void shouldRejectHostTypeUnderBasicCatalogWithRealValidator() {
        String hostCatalog = "https://example.com/catalogs/host/1.0";
        A2UiMessageValidator realValidator = new A2UiMessageValidator(registryWithStatusBadge(hostCatalog));
        A2UiActionService realService = new A2UiActionService(List.of(handler), metrics, realValidator);
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> messages = List.of(
                new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1),
                new A2UiMessage.UpdateComponents("main", List.of(
                        new A2UiMessage.ComponentDefinition(
                                "root", "StatusBadge", Map.of("text", "Approved")))));

        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(messages);

        assertThatThrownBy(() -> realService.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class)
                .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                .isEqualTo(A2UiActionErrorCodes.INVALID_ACTION_RESPONSE);
    }

    @Test
    void shouldAcceptHostTypeWhenCreateSurfacePinsHostCatalog() {
        String hostCatalog = "https://example.com/catalogs/host/1.0";
        A2UiMessageValidator realValidator = new A2UiMessageValidator(registryWithStatusBadge(hostCatalog));
        A2UiActionService realService = new A2UiActionService(List.of(handler), metrics, realValidator);
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> messages = List.of(
                new A2UiMessage.CreateSurface("main", hostCatalog),
                new A2UiMessage.UpdateComponents("main", List.of(
                        new A2UiMessage.ComponentDefinition(
                                "root", "StatusBadge", Map.of("text", "Approved")))));

        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(messages);

        A2UiIngressResult result = realService.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);
        assertThat(result.status()).isEqualTo(200);
        assertThat(result.messages()).hasSize(2);
    }

    @Test
    void shouldRejectUnconfirmedActionBeforeSupports() {
        A2UiAction userAction = new A2UiAction("approve", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        A2UiActionPolicy confirmApprove = name -> "approve".equals(name);
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler), metrics, validator, A2UiActionAllowList.empty(), confirmApprove);

        assertThatThrownBy(() -> restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class)
                .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                .isEqualTo(A2UiActionErrorCodes.CONFIRMATION_REQUIRED);
        verify(handler, never()).supports(any());
        verify(handler, never()).handle(any(), any(), nullable(A2UiRendererDataModel.class));
        verify(metrics).recordRouting(eq("event"), eq("rejected"), eq("unknown"), eq("confirmation"), any());
    }

    @Test
    void shouldHandleConfirmedActionWhenPolicyRequiresConfirmation() {
        A2UiAction userAction = new A2UiAction(
                "approve", "main", "btn-1", null, Map.of("confirmed", true));
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> responseMessages = List.of(
                new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1));
        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(responseMessages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());
        A2UiActionPolicy confirmApprove = name -> "approve".equals(name);
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler), metrics, validator, A2UiActionAllowList.empty(), confirmApprove);

        A2UiIngressResult result = restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);

        assertThat(result.status()).isEqualTo(200);
        assertThat(result.messages()).hasSize(1);
        verify(handler).supports(userAction);
        verify(handler).handle(userAction, "req-1", null);
    }

    @Test
    void nonePolicySucceedsWithoutConfirmedFlag() {
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> responseMessages = List.of(
                new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1));
        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(responseMessages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler), metrics, validator, A2UiActionAllowList.empty(), A2UiActionPolicy.none());

        A2UiIngressResult result = restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);

        assertThat(result.status()).isEqualTo(200);
        verify(handler).supports(userAction);
    }

    @Test
    void shouldRejectHandlerMessagesWithHiddenComponentTypeAfterValidate() {
        A2UiAction userAction = new A2UiAction("submit", "main", "btn-1", null, Map.of());
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> messages = List.of(
                new A2UiMessage.UpdateComponents("main", List.of(
                        new A2UiMessage.ComponentDefinition("root", "Button", Map.of("child", "label")))));
        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(messages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());
        A2UiSurfacePolicy hideButton = () -> Set.of("Button");
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler),
                metrics,
                validator,
                A2UiActionAllowList.empty(),
                A2UiActionPolicy.none(),
                hideButton);

        assertThatThrownBy(() -> restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS))
                .isInstanceOf(A2UiActionException.class)
                .extracting(ex -> ((A2UiActionException) ex).getErrorCode())
                .isEqualTo(A2UiActionErrorCodes.COMPONENT_NOT_ALLOWED);
        verify(metrics).recordRouting(eq("event"), eq("rejected"), eq("unknown"), eq("component"), any());
        verify(validator).validate(any(), any(A2UiValidationContext.class));
    }

    @Test
    void shouldHandleConfirmedActionWhenConfirmedFlagIsStringTrue() {
        A2UiAction userAction = new A2UiAction(
                "approve", "main", "btn-1", null, Map.of("confirmed", "true"));
        A2UiRendererToAgentMessage event = new A2UiRendererToAgentMessage(userAction, null);
        List<A2UiMessage> responseMessages = List.of(
                new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1));
        when(handler.supports(userAction)).thenReturn(true);
        when(handler.handle(any(), anyString(), nullable(A2UiRendererDataModel.class))).thenReturn(responseMessages);
        when(validator.validate(any(), any(A2UiValidationContext.class))).thenReturn(List.of());
        A2UiActionPolicy confirmApprove = name -> "approve".equals(name);
        A2UiActionService restricted = new A2UiActionService(
                List.of(handler), metrics, validator, A2UiActionAllowList.empty(), confirmApprove);

        A2UiIngressResult result = restricted.handleClientEvent(event, "req-1", A2UiCallerScope.ANONYMOUS);

        assertThat(result.status()).isEqualTo(200);
        verify(handler).handle(userAction, "req-1", null);
    }

    private static A2UiCatalogRegistry registryWithStatusBadge(String hostCatalog) {
        return A2UiCatalogRegistry.withContributions(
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
                }));
    }
}