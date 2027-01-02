package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ComparisonHarnessTest {

    @Test
    void keylessHarnessAgreesWithHostOnEveryShowcaseCase() {
        ComparisonReport report = ComparisonHarness.keyless().run(3);
        assertThat(report.cases()).isEqualTo(ShowcaseChoiceCases.all().size());
        assertThat(report.decisionAccuracy()).isEqualTo(1.0);
        assertThat(report.hostAccuracy()).isEqualTo(1.0);
        assertThat(report.decisionDeterminism()).isEqualTo(1.0);
        assertThat(report.liveCalls()).isFalse();
        assertThat(report.summary()).contains("keyless");
    }

    @Test
    void liveComparisonReportsSkipWhenNoKeyIsPresent() {
        if (LiveKeys.openAi().isEmpty() && LiveKeys.jev().isEmpty()) {
            String report = LiveComparison.run(1);
            assertThat(report).contains("No live numbers were measured");
        } else {
            assertThat(LiveKeys.openAi().isPresent() || LiveKeys.jev().isPresent()).isTrue();
        }
    }
}
