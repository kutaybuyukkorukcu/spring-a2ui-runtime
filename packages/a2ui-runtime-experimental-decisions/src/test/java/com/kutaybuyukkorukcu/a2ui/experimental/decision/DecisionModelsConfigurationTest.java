package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;

import com.kutaybuyukkorukcu.a2ui.experimental.decision.config.DecisionModelsConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class DecisionModelsConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DecisionModelsConfiguration.class));

    @Test
    void defaultContextHasNoDecisionClient() {
        runner.run(context -> assertThat(context).doesNotHaveBean(DecisionClient.class));
    }

    @Test
    void optInRegistersAClientWithoutChangingDefaultRuntime() {
        runner.withPropertyValues("a2ui.experimental.decision-models.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(DecisionClient.class);
                    if (LiveKeys.openAi().isEmpty() && LiveKeys.jev().isEmpty()) {
                        assertThat(context.getBean(DecisionClient.class)).isInstanceOf(StubDecisionClient.class);
                    }
                });
    }
}
