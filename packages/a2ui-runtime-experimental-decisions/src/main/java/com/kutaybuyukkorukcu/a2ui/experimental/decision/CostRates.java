package com.kutaybuyukkorukcu.a2ui.experimental.decision;

/**
 * Published rates checked 2026-12-20.
 * Decisions: https://developers.openai.com/api/docs/guides/decisions ($0.10 / 1M input, no output charge).
 * Chat gpt-6-luna Standard short: https://developers.openai.com/api/docs/pricing ($0.10 in / $0.50 out).
 * Jev 1.16: https://docs.typesafe.ai/models ($0.042 / 1M input; intro $0.021 through 2026-12-31).
 */
public final class CostRates {

    public static final double OPENAI_DECISION_INPUT_PER_MILLION = 0.10;
    public static final double OPENAI_CHAT_INPUT_PER_MILLION = 0.10;
    public static final double OPENAI_CHAT_OUTPUT_PER_MILLION = 0.50;
    public static final double JEV_INPUT_PER_MILLION = 0.042;

    private CostRates() {}

    public static double usd(String provider, int inputTokens, int outputTokens) {
        return switch (provider) {
            case "host-java", "stub" -> 0.0;
            case "openai-decisions-http", "openai-spring-ai" ->
                    inputTokens * OPENAI_DECISION_INPUT_PER_MILLION / 1_000_000d;
            case "chat-planner" ->
                    inputTokens * OPENAI_CHAT_INPUT_PER_MILLION / 1_000_000d
                            + outputTokens * OPENAI_CHAT_OUTPUT_PER_MILLION / 1_000_000d;
            case "jev-http" -> inputTokens * JEV_INPUT_PER_MILLION / 1_000_000d;
            default -> Double.NaN;
        };
    }
}
