package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/**
 * Plain HTTP client for {@code POST /v1/decisions}. Used by keyless tests against
 * a local stub server and as a fallback beside Spring AI {@code OpenAiDecisionModel}.
 */
public final class OpenAiHttpDecisionClient implements DecisionClient {

    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public OpenAiHttpDecisionClient(String baseUrl, String apiKey, String model) {
        this.baseUrl = trimSlash(baseUrl);
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public DecisionPick choose(String evidence, String question, List<ChoiceOption> options) {
        ObjectNode body = JsonHttp.mapper().createObjectNode();
        body.put("model", model);
        body.put("input", evidence);
        ArrayNode questions = body.putArray("questions");
        ObjectNode choice = questions.addObject();
        choice.put("type", "choice");
        choice.put("name", "pick");
        choice.put("instructions", question);
        ArrayNode choices = choice.putArray("choices");
        for (ChoiceOption option : options) {
            ObjectNode item = choices.addObject();
            item.put("value", option.value());
            item.put("description", option.description());
        }
        return execute(body, false);
    }

    @Override
    public DecisionPick yesNo(String evidence, String question) {
        ObjectNode body = JsonHttp.mapper().createObjectNode();
        body.put("model", model);
        body.put("input", evidence);
        ArrayNode questions = body.putArray("questions");
        ObjectNode predicate = questions.addObject();
        predicate.put("type", "predicate");
        predicate.put("name", "pick");
        predicate.put("instructions", question);
        return execute(body, true);
    }

    private DecisionPick execute(ObjectNode body, boolean yesNo) {
        long start = System.nanoTime();
        JsonNode response = JsonHttp.post(baseUrl + "/v1/decisions", apiKey, body.toString());
        long latency = System.nanoTime() - start;
        JsonNode answer = response.path("answers").path(0);
        int inputTokens = response.path("usage").path("input_tokens").asInt(0);
        int outputTokens = response.path("usage").path("output_tokens").asInt(0);
        if (yesNo) {
            double probability = answer.path("probability").asDouble();
            String value = probability >= 0.5 ? "allow" : "deny";
            return new DecisionPick(value, probability, latency, inputTokens, outputTokens, "openai-decisions-http");
        }
        String value = answer.path("choice").asText();
        double probability = probabilityOf(answer, value);
        return new DecisionPick(value, probability, latency, inputTokens, outputTokens, "openai-decisions-http");
    }

    private static double probabilityOf(JsonNode answer, String value) {
        for (JsonNode item : answer.path("probabilities")) {
            if (value.equals(item.path("value").asText())) {
                return item.path("probability").asDouble();
            }
        }
        return answer.path("confidence").asDouble(0.0);
    }

    private static String trimSlash(String baseUrl) {
        return baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }
}
