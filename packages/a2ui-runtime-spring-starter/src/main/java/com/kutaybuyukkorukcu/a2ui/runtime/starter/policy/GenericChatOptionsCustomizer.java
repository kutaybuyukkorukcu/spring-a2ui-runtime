package com.kutaybuyukkorukcu.a2ui.runtime.starter.policy;

import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.util.StringUtils;

import java.util.Objects;
import java.util.function.Consumer;

public class GenericChatOptionsCustomizer implements A2UiChatOptionsCustomizer {

    @Override
    public boolean supports(@NonNull A2UiProviderType providerType, @Nullable ChatOptions incomingOptions) {
        return true;
    }

    @Override
    public @NonNull ChatOptions customize(@Nullable ChatOptions incomingOptions, @NonNull A2UiGenerationPolicy policy) {
        if (incomingOptions == null || isDefaultChatOptions(incomingOptions)) {
            return buildDefaultChatOptions(incomingOptions, policy);
        }
        ChatOptions.Builder builder = incomingOptions.mutate();
        applyPolicy(builder, policy);
        return Objects.requireNonNull(builder.build());
    }

    private @NonNull ChatOptions buildDefaultChatOptions(@Nullable ChatOptions incomingOptions, @NonNull A2UiGenerationPolicy policy) {
        ChatOptions.Builder builder = ChatOptions.builder();
        copyGenericOptions(builder, incomingOptions);
        applyPolicy(builder, policy);
        return Objects.requireNonNull(builder.build());
    }

    private void copyGenericOptions(ChatOptions.Builder builder, @Nullable ChatOptions incomingOptions) {
        if (incomingOptions == null) return;
        applyIfPresent(incomingOptions.getModel(), builder::model);
        applyIfPresent(incomingOptions.getTemperature(), builder::temperature);
        applyIfPresent(incomingOptions.getTopP(), builder::topP);
        applyIfPresent(incomingOptions.getMaxTokens(), builder::maxTokens);
    }

    private void applyPolicy(ChatOptions.Builder builder, @NonNull A2UiGenerationPolicy policy) {
        applyTextIfPresent(policy.getModel(), builder::model);
        applyIfPresent(policy.getTemperature(), builder::temperature);
        applyIfPresent(policy.getTopP(), builder::topP);
        applyIfPresent(policy.getMaxTokens(), builder::maxTokens);
    }

    private void applyTextIfPresent(@Nullable String value, Consumer<String> applier) {
        if (StringUtils.hasText(value)) {
            applier.accept(Objects.requireNonNull(value));
        }
    }

    private <T> void applyIfPresent(@Nullable T value, Consumer<T> applier) {
        if (value != null) {
            applier.accept(value);
        }
    }

    private boolean isDefaultChatOptions(@NonNull ChatOptions incomingOptions) {
        return incomingOptions.getClass().getSimpleName().contains("DefaultChatOptions");
    }
}