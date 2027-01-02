package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.List;
import java.util.Locale;

/**
 * Keyless stand-in. Recovers the labeled showcase answers from evidence keywords
 * so {@code mvn verify} never needs a provider.
 */
public final class StubDecisionClient implements DecisionClient {

    @Override
    public DecisionPick choose(String evidence, String question, List<ChoiceOption> options) {
        String pick = heuristic(evidence, options);
        return DecisionPick.of(pick, 1.0, "stub");
    }

    @Override
    public DecisionPick yesNo(String evidence, String question) {
        String text = evidence.toLowerCase(Locale.ROOT);
        boolean deny = text.contains("empty")
                || text.contains("unresolved path")
                || text.contains("delete_ledger")
                || text.contains("/service");
        return DecisionPick.of(deny ? "deny" : "allow", deny ? 0.05 : 0.95, "stub");
    }

    private static String heuristic(String evidence, List<ChoiceOption> options) {
        String text = evidence.toLowerCase(Locale.ROOT);
        if (text.contains("delete_ledger")) {
            return firstPresent(options, "deny", "compose");
        }
        if (text.contains("capture_remaining") || text.contains("still unknown") || text.contains("unknown structure")
                || text.contains("no registered spec")) {
            return firstPresent(options, "compose", options.get(0).value());
        }
        if (text.contains("approved") || text.contains("rejected") || text.contains("clicked approve")
                || text.contains("clicked reject") || text.contains("ledger outcome")) {
            return firstPresent(options, "assemble:change-outcome", "compose");
        }
        if (text.contains("submit_change") || text.contains("approval surface") || text.contains("approval step")) {
            return firstPresent(options, "assemble:ops-approval", "compose");
        }
        if (text.contains("case brief") || text.contains("open record mig-311")) {
            return firstPresent(options, "assemble:case-brief", "compose");
        }
        return options.get(options.size() - 1).value();
    }

    private static String firstPresent(List<ChoiceOption> options, String preferred, String fallback) {
        return options.stream().anyMatch(option -> option.value().equals(preferred)) ? preferred : fallback;
    }
}
