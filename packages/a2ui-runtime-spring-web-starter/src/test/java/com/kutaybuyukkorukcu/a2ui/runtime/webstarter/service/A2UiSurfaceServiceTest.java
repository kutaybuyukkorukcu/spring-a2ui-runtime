package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import com.kutaybuyukkorukcu.a2ui.runtime.catalog.A2UiCatalogIds;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import com.kutaybuyukkorukcu.a2ui.runtime.slot.A2UiSlotDeclaration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceErrorCodes;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class A2UiSurfaceServiceTest {

    private A2UiSurfaceRuntime runtime;
    private A2UiSurfaceService service;

    @BeforeEach
    void setUp() {
        runtime = mock(A2UiSurfaceRuntime.class);
        service = new A2UiSurfaceService(runtime);
    }

    @Test
    void shouldThrowOnNullContent() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(null, null, null);

        StepVerifier.create(service.stream(request, "req-1", A2UiCatalogIds.BASIC_V1))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(((SurfaceExecutionException) error).getErrorCode())
                            .isEqualTo(SurfaceErrorCodes.CONTENT_REQUIRED);
                })
                .verify();
    }

    @Test
    void shouldThrowOnBlankContent() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest("  ", null, null);

        StepVerifier.create(service.stream(request, "req-1", A2UiCatalogIds.BASIC_V1))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(((SurfaceExecutionException) error).getErrorCode())
                            .isEqualTo(SurfaceErrorCodes.CONTENT_REQUIRED);
                })
                .verify();
    }

    @Test
    void shouldStreamMessages() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest("show a button", null, null);
        A2UiMessage msg = new A2UiMessage.CreateSurface("main", A2UiCatalogIds.BASIC_V1);
        when(runtime.stream(any(), anyString(), anyString()))
                .thenReturn(Flux.just(new A2UiRuntimeEvent.Surface(msg)));

        StepVerifier.create(service.stream(request, "req-1", A2UiCatalogIds.BASIC_V1))
                .assertNext(event -> {
                    assertThat(event).isInstanceOf(A2UiRuntimeEvent.Surface.class);
                    assertThat(((A2UiRuntimeEvent.Surface) event).message()).isEqualTo(msg);
                })
                .verifyComplete();
    }

    @Test
    void shouldDelegateGetActiveModelName() {
        when(runtime.getActiveModelName()).thenReturn("gpt-4o");
        assertThat(service.getActiveModelName()).isEqualTo("gpt-4o");
    }

    @Test
    void legacyConstructorRejectsUnknownSlotIdBeforeTheRuntime() {
        A2UiSurfaceService legacy = new A2UiSurfaceService(runtime, new A2UiWebProperties());
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "show a card", null, null, "missing", null);

        StepVerifier.create(legacy.stream(request, "req-1", A2UiCatalogIds.BASIC_V1))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(((SurfaceExecutionException) error).getErrorCode())
                            .isEqualTo(SurfaceErrorCodes.TRANSFORM_FAILED);
                    assertThat(error.getMessage()).contains("Unknown slot");
                })
                .verify();

        verify(runtime, never()).stream(any(), anyString(), anyString());
    }

    @Test
    void legacyConstructorRejectsInlineSlotTypeOutsideTheCatalog() {
        A2UiSurfaceRequest request = new A2UiSurfaceRequest(
                "show a card",
                null,
                null,
                null,
                new A2UiSlotDeclaration("kpi-card", List.of("NotAType"), null, Map.of(), null));

        StepVerifier.create(service.stream(request, "req-1", A2UiCatalogIds.BASIC_V1))
                .expectErrorSatisfies(error -> {
                    assertThat(error).isInstanceOf(SurfaceExecutionException.class);
                    assertThat(((SurfaceExecutionException) error).getErrorCode())
                            .isEqualTo(SurfaceErrorCodes.TRANSFORM_FAILED);
                    assertThat(error.getMessage()).contains("NotAType");
                })
                .verify();

        verify(runtime, never()).stream(any(), anyString(), anyString());
    }
}
