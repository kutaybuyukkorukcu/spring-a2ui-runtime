package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import org.junit.jupiter.api.Test;

class LiveComparisonTest {

    @Test
    void liveComparisonRunsOnlyWhenAKeyIsPresent() {
        assumeTrue("true".equalsIgnoreCase(System.getenv("A2UI_DECISION_LIVE")));
        assumeTrue(LiveKeys.openAi().isPresent() || LiveKeys.jev().isPresent());
        String report = LiveComparison.run(2);
        assertThat(report).contains("Decision rule:");
        if (LiveKeys.openAi().isPresent()) {
            assertThat(report).contains("openai live=");
        }
        if (LiveKeys.jev().isEmpty()) {
            assertThat(report).contains("No Jev numbers were measured");
        }
    }
}
