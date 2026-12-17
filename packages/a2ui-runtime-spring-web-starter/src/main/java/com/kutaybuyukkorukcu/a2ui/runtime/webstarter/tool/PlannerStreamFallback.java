package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import java.util.Locale;

/**
 * {@code call()} replaces {@code stream()} only when the model refuses streaming up front.
 * A chunk already seen, or a surface envelope already sent, is not that case.
 */
final class PlannerStreamFallback {

    static final String STREAMING_UNSUPPORTED = "streaming is not supported";

    private PlannerStreamFallback() {}

    static boolean allowed(Throwable error, boolean chunkSeen, boolean surfaceEmitted) {
        if (chunkSeen || surfaceEmitted || error == null) {
            return false;
        }
        Throwable current = error;
        for (int depth = 0; current != null && depth < 8; depth++) {
            if (current instanceof UnsupportedOperationException unsupported) {
                String message = unsupported.getMessage();
                return message != null
                        && message.toLowerCase(Locale.ROOT).contains(STREAMING_UNSUPPORTED);
            }
            current = current.getCause();
        }
        return false;
    }
}
