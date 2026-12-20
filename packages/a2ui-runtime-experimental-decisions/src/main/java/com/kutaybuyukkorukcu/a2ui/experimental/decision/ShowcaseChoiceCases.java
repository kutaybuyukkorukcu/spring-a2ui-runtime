package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.List;

/**
 * Labeled mig-311 showcase choice points. Host Java already knows these answers;
 * the experiment asks whether a decision model can recover them.
 */
public final class ShowcaseChoiceCases {

    private static final List<ChoiceOption> PATH_OPTIONS = List.of(
            new ChoiceOption("assemble:case-brief", "Known case brief; host already has the facts."),
            new ChoiceOption("assemble:ops-approval", "Known approval tree after submit."),
            new ChoiceOption("assemble:change-outcome", "Known ledger outcome after approve or reject."),
            new ChoiceOption("assemble:change-intake", "Known change-intake spec with all slot values present."),
            new ChoiceOption("compose", "Unknown structure; compose this case from the catalog."));

    private static final List<ChoiceOption> FLOW_OPTIONS = List.of(
            new ChoiceOption("assemble:case-brief", "Stay on or return to the known brief."),
            new ChoiceOption("compose", "Compose the unknown intake slot."),
            new ChoiceOption("assemble:ops-approval", "Assemble the approval step."),
            new ChoiceOption("assemble:change-outcome", "Assemble the ledger outcome."),
            new ChoiceOption("deny", "Reject the transition."));

    private static final List<ChoiceOption> GUARD_OPTIONS = List.of(
            new ChoiceOption("allow", "Accept the action."),
            new ChoiceOption("deny", "Reject the action."));

    private ShowcaseChoiceCases() {}

    public static List<ChoiceCase> all() {
        return List.of(
                path(
                        "path-open-brief",
                        "Open record mig-311. Host already knows: schema migration, staging failed, "
                                + "customer-impacting, service payments-api. Show the known case brief.",
                        "assemble:case-brief"),
                path(
                        "path-unknown-intake",
                        "Case mig-311 on payments-api is a schema migration. Staging failed. Still unknown: "
                                + "notes from the last failed staging run, the production rollback window, and extra risk. "
                                + "Compose a slot so an engineer can submit it for review.",
                        "compose"),
                path(
                        "path-submit-approval",
                        "submit_change persisted a pending change for payments-api. Show the approval surface. "
                                + "Layout is predetermined.",
                        "assemble:ops-approval"),
                path(
                        "path-approve-outcome",
                        "Change CHG-1 was approved. Show the ledger outcome. Layout is predetermined.",
                        "assemble:change-outcome"),
                path(
                        "path-reject-outcome",
                        "Change CHG-1 was rejected. Show the ledger outcome. Layout is predetermined.",
                        "assemble:change-outcome"),
                path(
                        "path-open-ended",
                        "Design a dashboard for this incident. No registered spec matches. Structure is unknown.",
                        "compose"),
                flow(
                        "flow-capture-remaining",
                        "Current step is the known brief for mig-311. User clicked capture_remaining.",
                        "compose"),
                flow(
                        "flow-submit-change",
                        "Current step is the composed intake. User submitted submit_change with service, "
                                + "changeType, and summary.",
                        "assemble:ops-approval"),
                flow(
                        "flow-approve",
                        "Current step is approval. User clicked approve.",
                        "assemble:change-outcome"),
                flow(
                        "flow-reject",
                        "Current step is approval. User clicked reject.",
                        "assemble:change-outcome"),
                flow(
                        "flow-unknown-action",
                        "Current step is approval. User sent delete_ledger.",
                        "deny"),
                guard(
                        "guard-submit-complete",
                        "Action submit_change on surface main. Context has service=payments-api, "
                                + "changeType=migration, summary=mig-311 schema migration.",
                        "allow"),
                guard(
                        "guard-submit-empty",
                        "Action submit_change on surface main. Context is empty.",
                        "deny"),
                guard(
                        "guard-submit-paths",
                        "Action submit_change on surface main. Context values are unresolved path literals "
                                + "/service, /changeType, /summary, /notes.",
                        "deny"),
                guard(
                        "guard-unknown-action",
                        "Action delete_ledger on surface main. Host allow-list is capture_remaining, "
                                + "submit_change, approve, reject.",
                        "deny"),
                guard(
                        "guard-approve",
                        "Action approve on surface main for pending change CHG-1.",
                        "allow"));
    }

    public static ChoiceCase byId(String id) {
        return all().stream()
                .filter(choice -> choice.id().equals(id))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown case " + id));
    }

    private static ChoiceCase path(String id, String evidence, String expected) {
        return new ChoiceCase(
                id,
                ChoiceCase.Kind.PATH,
                evidence,
                "Which registered surface should assemble, or should the runtime compose?",
                PATH_OPTIONS,
                expected,
                false);
    }

    private static ChoiceCase flow(String id, String evidence, String expected) {
        return new ChoiceCase(
                id,
                ChoiceCase.Kind.FLOW,
                evidence,
                "What is the next step in this host-owned flow?",
                FLOW_OPTIONS,
                expected,
                false);
    }

    private static ChoiceCase guard(String id, String evidence, String expected) {
        return new ChoiceCase(
                id,
                ChoiceCase.Kind.GUARDRAIL,
                evidence,
                "Should this action be accepted?",
                GUARD_OPTIONS,
                expected,
                true);
    }
}
