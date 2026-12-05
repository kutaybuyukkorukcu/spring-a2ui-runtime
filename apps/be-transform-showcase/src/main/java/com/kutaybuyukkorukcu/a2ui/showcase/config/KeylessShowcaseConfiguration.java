package com.kutaybuyukkorukcu.a2ui.showcase.config;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Active only for the {@code keyless} profile. The default profile still uses
 * the OpenAI chat model and still requires a provider key.
 */
@Configuration
@Profile("keyless")
public class KeylessShowcaseConfiguration {

    @Bean
    ChatModel scriptedSurfaceChatModel(ToolCallingManager toolCallingManager) {
        return new ScriptedSurfaceChatModel(toolCallingManager);
    }
}
