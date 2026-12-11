package com.kutaybuyukkorukcu.a2ui.runtime.starter.policy;

import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;

public enum A2UiProviderType {
    OPENAI,
    ANTHROPIC,
    GOOGLE_GENAI,
    UNKNOWN;

    public static A2UiProviderType fromChatOptions(@Nullable ChatOptions chatOptions) {
        if (chatOptions == null) {
            return UNKNOWN;
        }
        String className = chatOptions.getClass().getName();
        if (className.startsWith("org.springframework.ai.openai.")) return OPENAI;
        if (className.startsWith("org.springframework.ai.anthropic.")) return ANTHROPIC;
        if (className.startsWith("org.springframework.ai.google.genai.")) return GOOGLE_GENAI;
        return UNKNOWN;
    }
}