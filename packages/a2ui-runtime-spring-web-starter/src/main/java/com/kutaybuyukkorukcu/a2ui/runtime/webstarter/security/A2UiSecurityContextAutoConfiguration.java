package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.security;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.autoconfigure.A2UiWebAutoConfiguration;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRequestContextPropagator;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Activates only when Spring Security is on the classpath. Core artifacts do
 * not require Security.
 */
@AutoConfiguration(before = A2UiWebAutoConfiguration.class)
@ConditionalOnClass(name = "org.springframework.security.core.context.SecurityContextHolder")
@ConditionalOnProperty(prefix = "a2ui.web", name = "enabled", havingValue = "true", matchIfMissing = true)
public class A2UiSecurityContextAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public A2UiRequestContextPropagator a2UiRequestContextPropagator() {
        return new A2UiSecurityContextPropagator();
    }
}
