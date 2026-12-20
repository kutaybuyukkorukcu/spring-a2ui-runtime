package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HostChoiceBaselineTest {

    private final HostChoiceBaseline baseline = new HostChoiceBaseline();

    @Test
    void knownMig311BriefAssemblesWithoutAModel() {
        ChoiceCase open = ShowcaseChoiceCases.byId("path-open-brief");
        assertThat(baseline.pick(open).value()).isEqualTo("assemble:case-brief");
    }

    @Test
    void unknownMig311IntakeFallsBackToCompose() {
        ChoiceCase intake = ShowcaseChoiceCases.byId("path-unknown-intake");
        assertThat(baseline.pick(intake).value()).isEqualTo("compose");
    }

    @Test
    void captureRemainingRoutesToCompose() {
        ChoiceCase next = ShowcaseChoiceCases.byId("flow-capture-remaining");
        assertThat(baseline.pick(next).value()).isEqualTo("compose");
    }

    @Test
    void emptySubmitChangeIsDenied() {
        ChoiceCase guard = ShowcaseChoiceCases.byId("guard-submit-empty");
        assertThat(baseline.pick(guard).value()).isEqualTo("deny");
    }
}
