package com.kutaybuyukkorukcu.a2ui.experimental.decision.config;

import com.kutaybuyukkorukcu.a2ui.experimental.decision.DecisionClient;
import com.kutaybuyukkorukcu.a2ui.experimental.decision.JevHttpDecisionClient;
import com.kutaybuyukkorukcu.a2ui.experimental.decision.LiveKeys;
import com.kutaybuyukkorukcu.a2ui.experimental.decision.OpenAiSpringAiDecisionClient;
import com.kutaybuyukkorukcu.a2ui.experimental.decision.StubDecisionClient;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Isolated opt-in wiring. Hosts that do not add this module, or that leave
 * {@code a2ui.experimental.decision-models.enabled} unset, see no beans.
 * This configuration does not replace compose, assemble, or action routing.
 */
@AutoConfiguration
@EnableConfigurationProperties(DecisionModelsProperties.class)
@ConditionalOnProperty(prefix = "a2ui.experimental.decision-models", name = "enabled", havingValue = "true")
public class DecisionModelsConfiguration {

    @Bean
    public DecisionClient experimentalDecisionClient() {
        if (LiveKeys.jev().isPresent() && LiveKeys.openAi().isEmpty()) {
            return new JevHttpDecisionClient("https://api.typesafe.ai", LiveKeys.jev().orElseThrow(), "jev-1.16.0");
        }
        if (LiveKeys.openAi().isPresent()) {
            return new OpenAiSpringAiDecisionClient(
                    LiveKeys.openAi().orElseThrow(), LiveKeys.openAiSpringAiBaseUrl(), "gpt-6-luna");
        }
        return new StubDecisionClient();
    }
}
