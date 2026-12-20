package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.Optional;

public final class LiveKeys {

    private LiveKeys() {}

    public static Optional<String> openAi() {
        return firstPresent("OPENAI_API_KEY");
    }

    public static Optional<String> jev() {
        return firstPresent("TYPESAFE_API_KEY", "JEV_API_KEY");
    }

    public static String openAiBaseUrl() {
        String base = System.getenv("OPENAI_BASE_URL");
        if (base == null || base.isBlank()) {
            return "https://api.openai.com";
        }
        return trimSlash(base);
    }

    /** HTTP clients append {@code /v1/...} themselves. */
    public static String openAiHttpBaseUrl() {
        String base = openAiBaseUrl();
        return base.endsWith("/v1") ? base.substring(0, base.length() - 3) : base;
    }

    /** Spring AI 2.1 {@code OpenAiDecisionModel} expects a base URL that already includes {@code /v1}. */
    public static String openAiSpringAiBaseUrl() {
        String base = openAiHttpBaseUrl();
        return base + "/v1";
    }

    private static String trimSlash(String base) {
        return base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
    }

    private static Optional<String> firstPresent(String... names) {
        for (String name : names) {
            String value = System.getenv(name);
            if (value != null && !value.isBlank()) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
