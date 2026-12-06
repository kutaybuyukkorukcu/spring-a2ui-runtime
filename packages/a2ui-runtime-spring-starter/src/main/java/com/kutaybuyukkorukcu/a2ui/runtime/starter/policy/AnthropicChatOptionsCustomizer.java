package com.kutaybuyukkorukcu.a2ui.runtime.starter.policy;

import com.anthropic.models.messages.Model;
import org.springframework.ai.anthropic.AnthropicChatOptions;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;

/**
 * Applies deterministic model and token limits. Spring AI 2.1 discards temperature, topP, and topK on
 * the Anthropic wire; those policy fields are intentionally not copied here.
 */
public class AnthropicChatOptionsCustomizer implements A2UiChatOptionsCustomizer {

    @Override
    public boolean supports(@NonNull A2UiProviderType providerType, @Nullable ChatOptions incomingOptions) {
        return supportsProvider(A2UiProviderType.ANTHROPIC, providerType, incomingOptions, AnthropicChatOptions.class);
    }

    @Override
    public @NonNull ChatOptions customize(@Nullable ChatOptions incomingOptions, @NonNull A2UiGenerationPolicy policy) {
        AnthropicChatOptions.Builder builder = incomingOptions instanceof AnthropicChatOptions anthropic
                ? anthropic.mutate()
                : AnthropicChatOptions.builder();

        A2UiChatOptionsApply.textIfPresent(policy.getModel(), model -> builder.model(Model.of(model)));
        A2UiChatOptionsApply.ifPresent(policy.getMaxTokens(), builder::maxTokens);
        A2UiChatOptionsApply.copyToolCalling(incomingOptions, builder);
        return builder.build();
    }

    @Override
    public int getOrder() { return 120; }
}