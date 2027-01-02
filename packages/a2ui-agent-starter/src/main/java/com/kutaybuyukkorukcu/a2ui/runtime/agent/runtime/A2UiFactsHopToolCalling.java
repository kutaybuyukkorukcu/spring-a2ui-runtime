package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import io.micrometer.observation.ObservationRegistry;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.ai.tool.resolution.StaticToolCallbackResolver;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/**
 * Builds the facts hop's own tool loop. The resolver holds only allow-listed
 * callbacks, and resolution fallback stays off, so Spring AI cannot run an
 * unlisted tool.
 */
final class A2UiFactsHopToolCalling {

    private A2UiFactsHopToolCalling() {
    }

    static ToolCallingAdvisor.Builder<?> advisorBuilder(
            List<ToolCallback> allowedTools,
            ObservationRegistry observationRegistry,
            Environment environment,
            List<ToolCallConfirmationPolicy> confirmationPolicies,
            ToolExecutionEligibilityChecker eligibilityChecker,
            ToolExecutionExceptionProcessor exceptionProcessor) {
        var managerBuilder = ToolCallingManager.builder()
                .observationRegistry(observationRegistry)
                .toolCallbackResolver(new StaticToolCallbackResolver(allowedTools))
                .resolutionFallbackEnabled(false)
                .toolCallConfirmationPolicy(confirmationPolicy(environment, confirmationPolicies));
        if (exceptionProcessor != null) {
            managerBuilder.toolExecutionExceptionProcessor(exceptionProcessor);
        }
        ToolCallingAdvisor.Builder<?> advisorBuilder = ToolCallingAdvisor.builder()
                .toolCallingManager(managerBuilder.build());
        if (eligibilityChecker != null) {
            advisorBuilder.toolExecutionEligibilityChecker(eligibilityChecker);
        }
        return advisorBuilder;
    }

    static ToolCallConfirmationPolicy confirmationPolicy(
            Environment environment, List<ToolCallConfirmationPolicy> beans) {
        boolean enabled = environment.getProperty(
                "spring.ai.tools.confirmation.enabled", Boolean.class, Boolean.TRUE);
        ToolCallConfirmationPolicy policy = Boolean.FALSE.equals(enabled)
                ? ToolCallConfirmationPolicy.none()
                : ToolCallConfirmationPolicy.fromToolMetadata();
        List<String> named = confirmationTools(environment);
        if (!named.isEmpty()) {
            policy = policy.or(ToolCallConfirmationPolicy.forTools(named.toArray(String[]::new)));
        }
        if (beans != null) {
            for (ToolCallConfirmationPolicy bean : beans) {
                policy = policy.or(bean);
            }
        }
        return policy;
    }

    private static List<String> confirmationTools(Environment environment) {
        List<String> names = new ArrayList<>();
        for (int i = 0; ; i++) {
            String value = environment.getProperty("spring.ai.tools.confirmation.tools[" + i + "]");
            if (value == null) {
                break;
            }
            if (StringUtils.hasText(value)) {
                names.add(value.trim());
            }
        }
        if (!names.isEmpty()) {
            return names;
        }
        String csv = environment.getProperty("spring.ai.tools.confirmation.tools");
        if (!StringUtils.hasText(csv)) {
            return names;
        }
        for (String part : csv.split(",")) {
            if (StringUtils.hasText(part)) {
                names.add(part.trim());
            }
        }
        return names;
    }
}
