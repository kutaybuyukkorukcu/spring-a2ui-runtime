package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import org.springframework.http.codec.ServerSentEvent;

import java.util.LinkedHashMap;
import java.util.Map;

public final class A2UiSseEventMapper {

    private A2UiSseEventMapper() {
    }

    @SuppressWarnings("rawtypes")
    public static ServerSentEvent toSse(A2UiRuntimeEvent event) {
        return switch (event) {
            case A2UiRuntimeEvent.Surface surface -> ServerSentEvent.builder()
                    .event(surfaceEventName(surface.message()))
                    .data(surface.message())
                    .build();
            case A2UiRuntimeEvent.RunStarted runStarted -> ServerSentEvent.builder()
                    .event("runStarted")
                    .data(
                            Map.of(
                                    "runId", runStarted.runId(),
                                    "requestId", runStarted.requestId()))
                    .build();
            case A2UiRuntimeEvent.RunFinished runFinished -> ServerSentEvent.builder()
                    .event("runFinished")
                    .data(Map.of("runId", runFinished.runId()))
                    .build();
            case A2UiRuntimeEvent.RunError runError -> ServerSentEvent.builder()
                    .event("runError")
                    .data(
                            Map.of(
                                    "runId", runError.runId(),
                                    "errorCode", runError.errorCode(),
                                    "message", runError.message()))
                    .build();
            case A2UiRuntimeEvent.AssistantText assistantText -> {
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("runId", assistantText.runId());
                payload.put("delta", assistantText.delta());
                payload.put("final", assistantText.fin());
                yield ServerSentEvent.builder().event("assistantText").data(payload).build();
            }
            case A2UiRuntimeEvent.ToolProgress toolProgress -> ServerSentEvent.builder()
                    .event("toolProgress")
                    .data(
                            Map.of(
                                    "runId", toolProgress.runId(),
                                    "toolName", toolProgress.toolName(),
                                    "phase", toolProgress.phase()))
                    .build();
        };
    }

    private static String surfaceEventName(A2UiMessage message) {
        return switch (message) {
            case A2UiMessage.CreateSurface ignored -> "createSurface";
            case A2UiMessage.UpdateComponents ignored -> "updateComponents";
            case A2UiMessage.UpdateDataModel ignored -> "updateDataModel";
            case A2UiMessage.DeleteSurface ignored -> "deleteSurface";
            case A2UiMessage.CallRendererFunction ignored -> "callRendererFunction";
            case A2UiMessage.AgentFunctionResponse ignored -> "agentFunctionResponse";
        };
    }
}