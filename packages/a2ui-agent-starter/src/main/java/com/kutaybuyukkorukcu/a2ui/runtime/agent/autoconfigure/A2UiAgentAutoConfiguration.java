package com.kutaybuyukkorukcu.a2ui.runtime.agent.autoconfigure;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.properties.A2UiAgentProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiFactsHop;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiFactsHopChatModels;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiHostToolCatalog;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.autoconfigure.A2UiWebAutoConfiguration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRequestContextPropagator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import io.micrometer.observation.ObservationRegistry;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.Environment;

@AutoConfiguration(
        after = A2UiWebAutoConfiguration.class,
        afterName = {
                "org.springframework.ai.model.chat.client.autoconfigure.ChatClientAutoConfiguration",
                "org.springframework.ai.model.openai.autoconfigure.OpenAiChatAutoConfiguration",
                "org.springframework.ai.model.anthropic.autoconfigure.AnthropicChatAutoConfiguration",
                "org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiChatAutoConfiguration"
        })
@ConditionalOnClass({A2UiSurfaceRuntime.class, ChatModel.class})
@ConditionalOnBean(A2UiSurfaceRuntime.class)
@ConditionalOnProperty(prefix = "a2ui.agent", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(A2UiAgentProperties.class)
public class A2UiAgentAutoConfiguration {

    @Bean
    public A2UiHostToolCatalog a2UiHostToolCatalog(
            ApplicationContext applicationContext, A2UiAgentProperties properties) {
        return new A2UiHostToolCatalog(applicationContext, properties.getTools());
    }

    @Bean
    public SmartInitializingSingleton a2UiHostToolCatalogInitializer(A2UiHostToolCatalog toolCatalog) {
        return toolCatalog::initialize;
    }

    @Bean
    public A2UiFactsHop a2UiFactsHop(
            ApplicationContext applicationContext,
            A2UiHostToolCatalog toolCatalog,
            A2UiAgentProperties properties,
            Environment environment,
            ObjectProvider<ObservationRegistry> observationRegistry,
            ObjectProvider<ToolCallConfirmationPolicy> confirmationPolicies,
            ObjectProvider<ToolExecutionEligibilityChecker> eligibilityChecker,
            ObjectProvider<ToolExecutionExceptionProcessor> exceptionProcessor) {
        return new A2UiFactsHop(
                A2UiFactsHopChatModels.select(applicationContext, properties.getChatModel()),
                toolCatalog,
                properties.getMaxToolRounds(),
                factsHopAdvisors(applicationContext),
                observationRegistry.getIfUnique(() -> ObservationRegistry.NOOP),
                environment,
                confirmationPolicies.orderedStream().toList(),
                eligibilityChecker.getIfUnique(),
                exceptionProcessor.getIfUnique());
    }

    @Bean
    @Primary
    public A2UiSurfaceRuntime a2UiAgentFactsSurfaceRuntime(
            @Qualifier("a2UiSurfaceRuntime") A2UiSurfaceRuntime composeRuntime,
            A2UiFactsHop factsHop,
            A2UiWebProperties webProperties,
            A2UiRequestContextPropagator requestContext) {
        return new A2UiAgentFactsSurfaceRuntime(composeRuntime, factsHop, webProperties, requestContext);
    }

    static List<Advisor> factsHopAdvisors(ApplicationContext applicationContext) {
        List<Advisor> advisors = new ArrayList<>();
        for (String beanName : applicationContext.getBeanNamesForType(Advisor.class, false, false)) {
            Qualifier qualifier = applicationContext.findAnnotationOnBean(beanName, Qualifier.class);
            boolean namedForHop = A2UiFactsHop.FACTS_HOP_ADVISOR.equals(beanName);
            boolean qualifiedForHop = qualifier != null
                    && A2UiFactsHop.FACTS_HOP_ADVISOR.equals(qualifier.value());
            if (namedForHop || qualifiedForHop) {
                advisors.add(applicationContext.getBean(beanName, Advisor.class));
            }
        }
        return List.copyOf(advisors);
    }
}
