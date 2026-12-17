package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;

import java.util.List;

/**
 * What compose still has to write after generation. {@code emittedDuringCompose} means surface
 * envelopes were already sent on this attempt, so an empty {@code pendingWrites} list is success.
 */
public record GeneratedSurface(List<A2UiMessage> pendingWrites, boolean emittedDuringCompose) {

    public GeneratedSurface {
        pendingWrites = pendingWrites == null ? List.of() : List.copyOf(pendingWrites);
    }

    public static GeneratedSurface pending(List<A2UiMessage> messages) {
        return new GeneratedSurface(messages, false);
    }

    public static GeneratedSurface alreadyEmitted(List<A2UiMessage> stillPending) {
        return new GeneratedSurface(stillPending, true);
    }

    public boolean producedSurface() {
        return emittedDuringCompose || !pendingWrites.isEmpty();
    }
}
