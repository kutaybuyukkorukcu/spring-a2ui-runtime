package com.kutaybuyukkorukcu.a2ui.runtime.starter.policy;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.openai.OpenAiChatOptions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class A2UiChatOptionsCustomizerTest {

    @Test
    void openAiShouldPreserveHostMaxTokensWhenPolicyLeavesThemNull() {
        OpenAiChatOptions incoming = OpenAiChatOptions.builder()
                .maxTokens(2048)
                .seed(42)
                .build();
        A2UiGenerationPolicy policy = new A2UiGenerationPolicy();
        policy.setTemperature(0.0);
        policy.setTopP(1.0);

        OpenAiChatOptions customized = (OpenAiChatOptions) new OpenAiChatOptionsCustomizer()
                .customize(incoming, policy);

        assertThat(customized.getMaxTokens()).isEqualTo(2048);
        assertThat(customized.getSeed()).isEqualTo(42);
        assertThat(customized.getTemperature()).isEqualTo(0.0);
    }

    @Test
    void openAiShouldPreserveForcedToolChoiceWhenPolicyClearsResponseFormat() {
        String toolChoiceJson = "{\"type\":\"function\",\"function\":{\"name\":\"generateA2Ui\"}}";
        OpenAiChatOptions incoming = OpenAiChatOptions.builder()
                .toolChoice(toolChoiceJson)
                .build();
        A2UiGenerationPolicy policy = new A2UiGenerationPolicy();
        policy.setTemperature(0.0);
        policy.setResponseFormat(A2UiGenerationPolicyProperties.ResponseFormatMode.NONE);

        OpenAiChatOptions customized = (OpenAiChatOptions) new OpenAiChatOptionsCustomizer()
                .customize(incoming, policy);

        assertThat(String.valueOf(customized.getToolChoice())).contains("generateA2Ui");
        assertThat(customized.getResponseFormat()).isNull();
        assertThat(customized.getTemperature()).isEqualTo(0.0);
    }

    @Test
    void openAiShouldClearResponseFormatForNone() {
        OpenAiChatOptions incoming = OpenAiChatOptions.builder()
                .responseFormat(OpenAiChatModel.ResponseFormat.builder()
                        .type(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT)
                        .build())
                .build();
        A2UiGenerationPolicy policy = new A2UiGenerationPolicy();
        policy.setResponseFormat(A2UiGenerationPolicyProperties.ResponseFormatMode.NONE);

        OpenAiChatOptions customized = (OpenAiChatOptions) new OpenAiChatOptionsCustomizer()
                .customize(incoming, policy);

        assertThat(customized.getResponseFormat()).isNull();
    }

    @Test
    void openAiApplyEveryDeclaredResponseFormatMode() {
        for (A2UiGenerationPolicyProperties.ResponseFormatMode mode
                : A2UiGenerationPolicyProperties.ResponseFormatMode.values()) {
            A2UiGenerationPolicy policy = new A2UiGenerationPolicy();
            policy.setResponseFormat(mode);

            OpenAiChatOptions openAi = (OpenAiChatOptions) new OpenAiChatOptionsCustomizer()
                    .customize(null, policy);

            if (mode == A2UiGenerationPolicyProperties.ResponseFormatMode.NONE) {
                assertThat(openAi.getResponseFormat()).isNull();
            } else if (mode == A2UiGenerationPolicyProperties.ResponseFormatMode.JSON_OBJECT) {
                assertThat(openAi.getResponseFormat().getType()).isEqualTo(OpenAiChatModel.ResponseFormat.Type.JSON_OBJECT);
            } else {
                throw new AssertionError("undeclared response format mode " + mode);
            }
        }
    }

    @Test
    void anthropicShouldApplyModelAndMaxTokensWithoutSamplingFields() {
        org.springframework.ai.anthropic.AnthropicChatOptions incoming =
                org.springframework.ai.anthropic.AnthropicChatOptions.builder().maxTokens(2048).build();
        A2UiGenerationPolicy policy = new A2UiGenerationPolicy();
        policy.setModel("claude-sonnet-4-20250514");
        policy.setTemperature(0.0);
        policy.setTopP(0.5);
        policy.setMaxTokens(1024);

        var customized = (org.springframework.ai.anthropic.AnthropicChatOptions) new AnthropicChatOptionsCustomizer()
                .customize(incoming, policy);

        assertThat(customized.getMaxTokens()).isEqualTo(1024);
        assertThat(customized.getModel().toString()).contains("claude-sonnet-4-20250514");
    }

    @Test
    void genericShouldFailWhenMutateIsUnsupported() {
        A2UiGenerationPolicy policy = new A2UiGenerationPolicy();
        policy.setTemperature(0.0);

        assertThatThrownBy(() -> new GenericChatOptionsCustomizer().customize(new MutateUnsupportedChatOptions(), policy))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    private static final class MutateUnsupportedChatOptions implements ChatOptions {
        @Override
        public String getModel() {
            return "stub";
        }

        @Override
        public Double getFrequencyPenalty() {
            return null;
        }

        @Override
        public Integer getMaxTokens() {
            return 100;
        }

        @Override
        public Double getPresencePenalty() {
            return null;
        }

        @Override
        public List<String> getStopSequences() {
            return List.of();
        }

        @Override
        public Double getTemperature() {
            return 0.5;
        }

        @Override
        public Integer getTopK() {
            return null;
        }

        @Override
        public Double getTopP() {
            return 1.0;
        }

        @Override
        public ChatOptions.Builder mutate() {
            throw new UnsupportedOperationException("mutate");
        }
    }
}