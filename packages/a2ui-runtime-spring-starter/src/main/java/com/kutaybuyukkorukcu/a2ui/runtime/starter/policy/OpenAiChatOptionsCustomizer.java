package com.kutaybuyukkorukcu.a2ui.runtime.starter.policy;

import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;

public class OpenAiChatOptionsCustomizer implements A2UiChatOptionsCustomizer {

    @Override
    public boolean supports(@NonNull A2UiProviderType providerType, @Nullable ChatOptions incomingOptions) {
        return supportsProvider(A2UiProviderType.OPENAI, providerType, incomingOptions, OpenAiChatOptions.class);
    }

    @Override
    public @NonNull ChatOptions customize(@Nullable ChatOptions incomingOptions, @NonNull A2UiGenerationPolicy policy) {
        OpenAiChatOptions.Builder builder = incomingOptions instanceof OpenAiChatOptions openAi
                ? openAi.mutate()
                : OpenAiChatOptions.builder();

        A2UiChatOptionsApply.textIfPresent(policy.getModel(), builder::model);
        A2UiChatOptionsApply.ifPresent(policy.getTemperature(), builder::temperature);
        A2UiChatOptionsApply.ifPresent(policy.getTopP(), builder::topP);
        A2UiChatOptionsApply.ifPresent(policy.getSeed(), builder::seed);
        A2UiChatOptionsApply.ifPresent(policy.getMaxTokens(), builder::maxTokens);
        A2UiChatOptionsApply.ifPresent(policy.getMaxCompletionTokens(), builder::maxCompletionTokens);
        if (policy.getResponseFormat() != null) {
            builder.responseFormat(toResponseFormat(policy.getResponseFormat()));
        }
        A2UiChatOptionsApply.copyToolCalling(incomingOptions, builder);
        return builder.build();
    }

    @Override
    public int getOrder() { return 100; }

    private OpenAiChatModel.ResponseFormat toResponseFormat(@NonNull A2UiGenerationPolicyProperties.ResponseFormatMode mode) {
        if (mode == A2UiGenerationPolicyProperties.ResponseFormatMode.NONE) {
            return null;
        }
        if (mode == A2UiGenerationPolicyProperties.ResponseFormatMode.JSON_OBJECT) {
            return OpenAiChatModel.ResponseFormat.builder()
                    .type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT)
                    .build();
        }
        throw new IllegalArgumentException("Unsupported OpenAI response format mode: " + mode);
    }
}