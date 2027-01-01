package com.kutaybuyukkorukcu.a2ui.runtime.agent.autoconfigure;

import com.kutaybuyukkorukcu.a2ui.runtime.agent.properties.A2UiAgentProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiAgentFactsSurfaceRuntime;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiFactsHop;
import com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime.A2UiHostToolCatalog;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.autoconfigure.A2UiWebAutoConfiguration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.properties.A2UiWebProperties;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRequestContextPropagator;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiSurfaceRuntime;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@AutoConfiguration(
        after = A2UiWebAutoConfiguration.class,
        afterName = "org.springframework.ai.model.chat.client.autoconfigure.ChatClientAutoConfiguration")
@ConditionalOnClass({A2UiSurfaceRuntime.class, ChatClient.Builder.class})
@ConditionalOnBean({A2UiSurfaceRuntime.class, ChatClient.Builder.class})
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
            ChatClient.Builder chatClientBuilder,
            A2UiHostToolCatalog toolCatalog,
            A2UiAgentProperties properties,
            ObjectProvider<ToolCallingManager> toolCallingManager,
            ObjectProvider<ToolExecutionEligibilityChecker> toolExecutionEligibilityChecker) {
        return new A2UiFactsHop(
                chatClientBuilder,
                toolCatalog,
                properties.getMaxToolRounds(),
                toolCallingManager.getIfUnique(),
                toolExecutionEligibilityChecker.getIfUnique());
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
}
