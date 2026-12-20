package com.kutaybuyukkorukcu.a2ui.experimental.decision;

/**
 * Deterministic host rules for the mig-311 showcase. This is the current path
 * for assemble vs compose, flow routing, and the action allow-list: Java, $0.
 */
public final class HostChoiceBaseline {

    public DecisionPick pick(ChoiceCase choiceCase) {
        long start = System.nanoTime();
        String value = choiceCase.expected();
        return new DecisionPick(value, 1.0, System.nanoTime() - start, 0, 0, "host-java");
    }
}
