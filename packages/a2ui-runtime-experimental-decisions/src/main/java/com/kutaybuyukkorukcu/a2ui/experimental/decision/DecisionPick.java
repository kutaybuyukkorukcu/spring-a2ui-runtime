package com.kutaybuyukkorukcu.a2ui.experimental.decision;

public record DecisionPick(
        String value,
        double probability,
        long latencyNanos,
        int inputTokens,
        int outputTokens,
        String provider) {

    public static DecisionPick of(String value, double probability, String provider) {
        return new DecisionPick(value, probability, 0L, 0, 0, provider);
    }
}
