package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;

/**
 * TypeSafe Jev has no Spring AI client in this reactor. Calls {@code POST /v1/systemone}.
 */
public final class JevHttpDecisionClient implements DecisionClient {

    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public JevHttpDecisionClient(String baseUrl, String apiKey, String model) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public DecisionPick choose(String evidence, String question, List<ChoiceOption> options) {
        ObjectNode body = JsonHttp.mapper().createObjectNode();
        body.put("model", model);
        body.put("state", evidence);
        ObjectNode questions = body.putObject("questions");
        ObjectNode choice = questions.putObject("pick");
        choice.put("type", "choice");
        choice.put("instructions", question);
        ObjectNode criteria = choice.putObject("criteria");
        for (ChoiceOption option : options) {
            criteria.put(option.value(), option.description());
        }
        return execute(body, false);
    }

    @Override
    public DecisionPick yesNo(String evidence, String question) {
        ObjectNode body = JsonHttp.mapper().createObjectNode();
        body.put("model", model);
        body.put("state", evidence);
        ObjectNode questions = body.putObject("questions");
        ObjectNode noul = questions.putObject("pick");
        noul.put("type", "noul");
        noul.put("instructions", question);
        return execute(body, true);
    }

    private DecisionPick execute(ObjectNode body, boolean yesNo) {
        long start = System.nanoTime();
        JsonNode response = JsonHttp.post(baseUrl + "/v1/systemone", apiKey, body.toString());
        long latency = System.nanoTime() - start;
        JsonNode answer = response.path("answers").path("pick");
        int inputTokens = response.path("usage").path("input_tokens").asInt(0);
        int outputTokens = response.path("usage").path("output_tokens").asInt(0);
        if (yesNo) {
            double probability = answer.path("noul").asDouble();
            String value = probability >= 0.5 ? "allow" : "deny";
            return new DecisionPick(value, probability, latency, inputTokens, outputTokens, "jev-http");
        }
        String value = answer.path("choice").asText();
        double probability = answer.path("probabilities").path(value).asDouble(answer.path("confidence").asDouble(0.0));
        return new DecisionPick(value, probability, latency, inputTokens, outputTokens, "jev-http");
    }
}
