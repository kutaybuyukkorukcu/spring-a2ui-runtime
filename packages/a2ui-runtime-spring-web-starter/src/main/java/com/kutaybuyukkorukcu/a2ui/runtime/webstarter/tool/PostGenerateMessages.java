package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;

import java.util.List;

/**
 * Post-generate envelopes are the rendered messages that were not already written.
 * The input is the commit flag, not whether a partial tool-argument delta was observed.
 */
final class PostGenerateMessages {

    private PostGenerateMessages() {}

    static List<A2UiMessage> select(List<A2UiMessage> rendered, boolean surfaceEnvelopeCommitted) {
        if (rendered == null || rendered.isEmpty()) {
            return List.of();
        }
        if (!surfaceEnvelopeCommitted) {
            return List.copyOf(rendered);
        }
        return rendered.stream()
                .filter(A2UiMessage.UpdateDataModel.class::isInstance)
                .toList();
    }
}
