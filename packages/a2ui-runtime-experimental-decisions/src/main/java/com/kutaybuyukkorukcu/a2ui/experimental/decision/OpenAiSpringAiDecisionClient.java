package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.List;
import java.util.Map;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.ChoiceAnswer;
import org.springframework.ai.decision.answer.YesNoAnswer;
import org.springframework.ai.decision.question.ChoiceQuestion;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.ai.openai.OpenAiDecisionModel;
import org.springframework.ai.openai.OpenAiDecisionOptions;

/**
 * Live OpenAI Decisions API through Spring AI 2.1 {@link OpenAiDecisionModel}.
 */
public final class OpenAiSpringAiDecisionClient implements DecisionClient {

    private final OpenAiDecisionModel model;

    public OpenAiSpringAiDecisionClient(String apiKey, String baseUrl, String modelName) {
        OpenAiDecisionOptions options = OpenAiDecisionOptions.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .model(modelName)
                .build();
        this.model = OpenAiDecisionModel.builder().options(options).build();
    }

    @Override
    public DecisionPick choose(String evidence, String question, List<ChoiceOption> options) {
        ChoiceQuestion.Builder builder = ChoiceQuestion.builder().text(question);
        for (ChoiceOption option : options) {
            builder.option(option.value(), option.description());
        }
        long start = System.nanoTime();
        DecisionResponse response = model.call(evidence, Map.of("pick", builder.build()));
        long latency = System.nanoTime() - start;
        ChoiceAnswer answer = response.getChoice("pick");
        int input = tokens(response, true);
        int output = tokens(response, false);
        Double probability = answer.getProbability();
        return new DecisionPick(
                answer.getValue(),
                probability == null ? 0.0 : probability,
                latency,
                input,
                output,
                "openai-spring-ai");
    }

    @Override
    public DecisionPick yesNo(String evidence, String question) {
        long start = System.nanoTime();
        DecisionResponse response = model.call(evidence, Map.of("pick", YesNoQuestion.of(question)));
        long latency = System.nanoTime() - start;
        YesNoAnswer answer = response.getYesNo("pick");
        String value = answer.isYes() ? "allow" : "deny";
        return new DecisionPick(
                value, answer.getProbability(), latency, tokens(response, true), tokens(response, false), "openai-spring-ai");
    }

    private static int tokens(DecisionResponse response, boolean input) {
        if (response.getMetadata() == null || response.getMetadata().getUsage() == null) {
            return 0;
        }
        Integer value = input
                ? response.getMetadata().getUsage().getPromptTokens()
                : response.getMetadata().getUsage().getCompletionTokens();
        return value == null ? 0 : value;
    }
}
