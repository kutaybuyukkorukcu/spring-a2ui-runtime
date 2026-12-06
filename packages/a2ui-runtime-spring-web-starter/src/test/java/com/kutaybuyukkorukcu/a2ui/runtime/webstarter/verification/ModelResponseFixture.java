package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.verification;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;
import java.util.Map;

/**
 * One stored {@code renderA2Ui} tool-call recording. {@code catalogId} is the
 * v1.0 basic catalog the replay runs against. Component trees stay as recorded.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ModelResponseFixture(
        String id,
        String prompt,
        String catalogId,
        String model,
        RenderPayload render,
        List<RenderPayload> renders,
        String expect) {

    public List<RenderPayload> renderSequence() {
        if (renders != null && !renders.isEmpty()) {
            return List.copyOf(renders);
        }
        if (render != null) {
            return List.of(render);
        }
        return List.of();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record RenderPayload(
            String surfaceId,
            String root,
            List<Map<String, Object>> components,
            Map<String, Object> data) {
    }
}
