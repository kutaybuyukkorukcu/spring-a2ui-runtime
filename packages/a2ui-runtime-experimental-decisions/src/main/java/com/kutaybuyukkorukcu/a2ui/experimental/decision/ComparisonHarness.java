package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Decision rule written before measurement:
 * adopt a choice point only if the decision model matches the labeled host rule
 * on every showcase case, repeats the same pick, and is cheaper than the chat
 * planner. Host Java is already $0 and exact on these labeled cases, so a match
 * is not a reason to replace host Java.
 */
public final class ComparisonHarness {

    private final HostChoiceBaseline host;
    private final Function<ChoiceCase, DecisionPick> decision;
    private final Function<ChoiceCase, DecisionPick> planner;
    private final boolean liveCalls;
    private final String notes;

    public ComparisonHarness(
            HostChoiceBaseline host,
            Function<ChoiceCase, DecisionPick> decision,
            Function<ChoiceCase, DecisionPick> planner,
            boolean liveCalls,
            String notes) {
        this.host = host;
        this.decision = decision;
        this.planner = planner;
        this.liveCalls = liveCalls;
        this.notes = notes;
    }

    public static ComparisonHarness keyless() {
        StubDecisionClient stub = new StubDecisionClient();
        return new ComparisonHarness(
                new HostChoiceBaseline(),
                choice -> pick(stub, choice),
                choice -> pick(stub, choice),
                false,
                "keyless stub; no provider call");
    }

    public ComparisonReport run(int repeats) {
        if (repeats < 1) {
            throw new IllegalArgumentException("repeats must be >= 1");
        }
        List<ChoiceCase> cases = ShowcaseChoiceCases.all();
        int hostHits = 0;
        int decisionHits = 0;
        int plannerHits = 0;
        int decisionStable = 0;
        int plannerStable = 0;
        List<Long> hostLat = new ArrayList<>();
        List<Long> decisionLat = new ArrayList<>();
        List<Long> plannerLat = new ArrayList<>();
        double decisionUsd = 0;
        double plannerUsd = 0;
        int decisionCalls = 0;
        int plannerCalls = 0;
        String decisionProvider = "none";
        String plannerProvider = "none";
        List<String> misses = new ArrayList<>();

        for (ChoiceCase choice : cases) {
            DecisionPick hostPick = host.pick(choice);
            hostLat.add(hostPick.latencyNanos());
            if (choice.expected().equals(hostPick.value())) {
                hostHits++;
            }

            List<String> decisionValues = new ArrayList<>();
            List<String> plannerValues = new ArrayList<>();
            DecisionPick lastDecision = null;
            DecisionPick lastPlanner = null;
            for (int i = 0; i < repeats; i++) {
                lastDecision = decision.apply(choice);
                lastPlanner = planner.apply(choice);
                decisionValues.add(lastDecision.value());
                plannerValues.add(lastPlanner.value());
                decisionLat.add(lastDecision.latencyNanos());
                plannerLat.add(lastPlanner.latencyNanos());
                decisionUsd += CostRates.usd(
                        lastDecision.provider(), lastDecision.inputTokens(), lastDecision.outputTokens());
                plannerUsd += CostRates.usd(
                        lastPlanner.provider(), lastPlanner.inputTokens(), lastPlanner.outputTokens());
                decisionCalls++;
                plannerCalls++;
                decisionProvider = lastDecision.provider();
                plannerProvider = lastPlanner.provider();
            }
            if (choice.expected().equals(lastDecision.value())) {
                decisionHits++;
            } else {
                misses.add(choice.id() + " decision=" + lastDecision.value() + " expected=" + choice.expected());
            }
            if (choice.expected().equals(lastPlanner.value())) {
                plannerHits++;
            } else {
                misses.add(choice.id() + " planner=" + lastPlanner.value() + " expected=" + choice.expected());
            }
            if (unique(decisionValues) == 1) {
                decisionStable++;
            }
            if (unique(plannerValues) == 1) {
                plannerStable++;
            }
        }

        int n = cases.size();
        return new ComparisonReport(
                liveCalls,
                n,
                repeats,
                hostHits / (double) n,
                decisionHits / (double) n,
                plannerHits / (double) n,
                decisionStable / (double) n,
                plannerStable / (double) n,
                p50Ms(hostLat),
                p50Ms(decisionLat),
                p50Ms(plannerLat),
                decisionCalls == 0 ? 0 : decisionUsd / decisionCalls,
                plannerCalls == 0 ? 0 : plannerUsd / plannerCalls,
                decisionProvider,
                plannerProvider,
                List.copyOf(misses),
                notes);
    }

    public static DecisionPick pick(DecisionClient client, ChoiceCase choice) {
        if (choice.yesNo()) {
            return client.yesNo(choice.evidence(), choice.question());
        }
        return client.choose(choice.evidence(), choice.question(), choice.options());
    }

    public static DecisionPick pick(ChatPlannerBaseline planner, ChoiceCase choice) {
        if (choice.yesNo()) {
            return planner.yesNo(choice.evidence(), choice.question());
        }
        return planner.choose(choice.evidence(), choice.question(), choice.options());
    }

    private static int unique(List<String> values) {
        return (int) values.stream().filter(Objects::nonNull).distinct().count();
    }

    private static double p50Ms(List<Long> nanos) {
        if (nanos.isEmpty()) {
            return 0;
        }
        List<Long> sorted = nanos.stream().sorted().toList();
        return sorted.get(sorted.size() / 2) / 1_000_000d;
    }

    public static String recommend(ComparisonReport report) {
        if (!report.liveCalls()) {
            return "No live numbers. Keep host Java on labeled showcase steps. Revisit after a live run.";
        }
        boolean decisionPerfect = report.decisionAccuracy() == 1.0 && report.decisionDeterminism() == 1.0;
        if (report.hostAccuracy() == 1.0) {
            if (decisionPerfect) {
                return "Reject replacing host Java on these labeled steps: host is already $0 and exact. "
                        + "Decision models may still be revisited for unlabeled intent, not for mig-311 assemble/flow/guard.";
            }
            return "Reject: decision model missed labeled host rules that Java already gets right at $0.";
        }
        return "Revisit: host baseline was not exact on this fixture set.";
    }

    public static Map<String, String> perKindAccuracy(
            Function<ChoiceCase, DecisionPick> picker) {
        Map<ChoiceCase.Kind, int[]> counts = new LinkedHashMap<>();
        for (ChoiceCase.Kind kind : ChoiceCase.Kind.values()) {
            counts.put(kind, new int[] {0, 0});
        }
        for (ChoiceCase choice : ShowcaseChoiceCases.all()) {
            int[] pair = counts.get(choice.kind());
            pair[1]++;
            if (choice.expected().equals(picker.apply(choice).value())) {
                pair[0]++;
            }
        }
        Map<String, String> out = new LinkedHashMap<>();
        counts.forEach((kind, pair) -> out.put(
                kind.name().toLowerCase(Locale.ROOT), pair[0] + "/" + pair[1]));
        return out;
    }
}
