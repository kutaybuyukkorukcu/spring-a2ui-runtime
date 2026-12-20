package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Current LLM-shaped planner path for a closed choice: ask a chat model to pick
 * one option and parse JSON. Host Java remains the actual showcase path.
 */
public final class ChatPlannerBaseline {

    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public ChatPlannerBaseline(String baseUrl, String apiKey, String model) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
    }

    public DecisionPick choose(String evidence, String question, List<ChoiceOption> options) {
        String allowed = options.stream().map(ChoiceOption::value).collect(Collectors.joining(", "));
        ObjectNode body = JsonHttp.mapper().createObjectNode();
        body.put("model", model);
        ArrayNode messages = body.putArray("messages");
        ObjectNode system = messages.addObject();
        system.put("role", "system");
        system.put(
                "content",
                "Pick exactly one option. Reply with JSON only: {\"pick\":\"<option>\"}. Allowed: " + allowed);
        ObjectNode user = messages.addObject();
        user.put("role", "user");
        user.put("content", question + "\n\n" + evidence + "\n\nOptions:\n" + describe(options));
        long start = System.nanoTime();
        JsonNode response = JsonHttp.post(baseUrl + "/v1/chat/completions", apiKey, body.toString());
        long latency = System.nanoTime() - start;
        String content = response.path("choices").path(0).path("message").path("content").asText("");
        String pick = parsePick(content, options);
        int input = response.path("usage").path("prompt_tokens").asInt(0);
        int output = response.path("usage").path("completion_tokens").asInt(0);
        return new DecisionPick(pick, 1.0, latency, input, output, "chat-planner");
    }

    public DecisionPick yesNo(String evidence, String question) {
        return choose(
                evidence,
                question,
                List.of(new ChoiceOption("allow", "Accept."), new ChoiceOption("deny", "Reject.")));
    }

    private static String describe(List<ChoiceOption> options) {
        StringBuilder text = new StringBuilder();
        for (ChoiceOption option : options) {
            text.append("- ").append(option.value()).append(": ").append(option.description()).append('\n');
        }
        return text.toString();
    }

    private static String parsePick(String content, List<ChoiceOption> options) {
        String trimmed = content.trim();
        try {
            JsonNode node = JsonHttp.mapper().readTree(trimmed.replace("```json", "").replace("```", "").trim());
            String pick = node.path("pick").asText("");
            if (options.stream().anyMatch(option -> option.value().equals(pick))) {
                return pick;
            }
        } catch (Exception ignored) {
            // Fall through to substring match.
        }
        for (ChoiceOption option : options) {
            if (trimmed.contains(option.value())) {
                return option.value();
            }
        }
        return "unparsed";
    }
}
