package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.tool;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Build check for the PR #84 regression class: post-generate emission and the
 * {@code call()} fallback must not key off "a partial delta was seen".
 */
class ProgressiveEmitGuardrailTest {

    @Test
    void postGenerateSelectionDoesNotReadWhetherPartialsWereSeen() throws Exception {
        String source = Files.readString(mainSource(
                "com/kutaybuyukkorukcu/a2ui/runtime/webstarter/tool/DynamicRenderSession.java"));
        int start = source.indexOf("List<A2UiMessage> messagesForPostGenerateEmit()");
        int end = source.indexOf("public boolean sawPartialRenderArgument()");
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        assertThat(source.substring(start, end)).doesNotContain("sawPartialRenderArgument");
    }

    @Test
    void plannerFallbackDoesNotCatchEveryUnsupportedOperationException() throws Exception {
        String source = Files.readString(mainSource(
                "com/kutaybuyukkorukcu/a2ui/runtime/webstarter/tool/A2UiDynamicTools.java"));
        assertThat(source).doesNotContain("catch (UnsupportedOperationException");
    }

    @Test
    void closeDoesNotGiveEachWorkerAFreshDeadline() throws Exception {
        String source = Files.readString(mainSource(
                "com/kutaybuyukkorukcu/a2ui/runtime/webstarter/runtime/A2UiComposeExecutor.java"));
        int start = source.indexOf("public void close()");
        int end = source.indexOf("private final class ComposeThreadFactory");
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        assertThat(source.substring(start, end)).doesNotContain("remaining = CLOSE_TIMEOUT");
    }

    private static Path mainSource(String relative) {
        Path direct = Path.of("src/main/java").resolve(relative);
        if (Files.exists(direct)) {
            return direct;
        }
        return Path.of("packages/a2ui-runtime-spring-web-starter/src/main/java").resolve(relative);
    }
}
