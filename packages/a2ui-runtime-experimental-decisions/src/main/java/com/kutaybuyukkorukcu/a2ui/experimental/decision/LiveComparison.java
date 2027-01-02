package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/**
 * Live comparison entry point. Skips provider calls when the matching env key is absent.
 *
 * <pre>
 * mvn -pl packages/a2ui-runtime-experimental-decisions -DskipTests exec:java \
 *   -Dexec.mainClass=com.kutaybuyukkorukcu.a2ui.experimental.decision.LiveComparison
 * </pre>
 */
public final class LiveComparison {

    private LiveComparison() {}

    public static void main(String[] args) throws Exception {
        int repeats = args.length > 0 ? Integer.parseInt(args[0]) : 5;
        Path out = Path.of(args.length > 1 ? args[1] : "decision-models-live-report.txt");
        String report = run(repeats);
        Files.writeString(out, report);
        System.out.print(report);
    }

    public static String run(int repeats) {
        Optional<String> openAi = LiveKeys.openAi();
        Optional<String> jev = LiveKeys.jev();
        StringBuilder text = new StringBuilder();
        text.append("Decision rule: adopt a choice point only if the decision model matches every labeled host rule, repeats the same pick, and beats the chat planner on cost. Host Java is $0.\n");
        text.append("OPENAI_API_KEY present: ").append(openAi.isPresent()).append('\n');
        text.append("TYPESAFE_API_KEY/JEV_API_KEY present: ").append(jev.isPresent()).append('\n');

        if (openAi.isEmpty() && jev.isEmpty()) {
            ComparisonReport keyless = ComparisonHarness.keyless().run(repeats);
            text.append("No live numbers were measured.\n");
            text.append(keyless.summary()).append('\n');
            text.append(ComparisonHarness.recommend(keyless)).append('\n');
            return text.toString();
        }

        if (openAi.isPresent()) {
            String key = openAi.get();
            OpenAiSpringAiDecisionClient decisions =
                    new OpenAiSpringAiDecisionClient(key, LiveKeys.openAiSpringAiBaseUrl(), "gpt-6-luna");
            ChatPlannerBaseline planner =
                    new ChatPlannerBaseline(LiveKeys.openAiHttpBaseUrl(), key, "gpt-6-luna");
            // Warmup, discarded from the report.
            ComparisonHarness.pick(decisions, ShowcaseChoiceCases.byId("path-open-brief"));
            ComparisonHarness.pick(planner, ShowcaseChoiceCases.byId("path-open-brief"));
            ComparisonHarness harness = new ComparisonHarness(
                    new HostChoiceBaseline(),
                    choice -> ComparisonHarness.pick(decisions, choice),
                    choice -> ComparisonHarness.pick(planner, choice),
                    true,
                    "live OpenAI Decisions API gpt-6-luna vs chat gpt-6-luna; warmup discarded");
            ComparisonReport report = harness.run(repeats);
            text.append("openai ").append(report.summary()).append('\n');
            text.append(ComparisonHarness.recommend(report)).append('\n');
        } else {
            text.append("OpenAI live comparison skipped: no OPENAI_API_KEY.\n");
        }

        if (jev.isPresent()) {
            JevHttpDecisionClient decisions =
                    new JevHttpDecisionClient("https://api.typesafe.ai", jev.get(), "jev-1.16.0");
            ChatPlannerBaseline planner = openAi
                    .map(key -> new ChatPlannerBaseline(LiveKeys.openAiHttpBaseUrl(), key, "gpt-6-luna"))
                    .orElse(null);
            ComparisonHarness.pick(decisions, ShowcaseChoiceCases.byId("path-open-brief"));
            ComparisonHarness harness = new ComparisonHarness(
                    new HostChoiceBaseline(),
                    choice -> ComparisonHarness.pick(decisions, choice),
                    planner == null
                            ? choice -> DecisionPick.of("skipped", 0, "chat-planner")
                            : choice -> ComparisonHarness.pick(planner, choice),
                    true,
                    "live Jev jev-1.16.0");
            ComparisonReport report = harness.run(repeats);
            text.append("jev ").append(report.summary()).append('\n');
            text.append(ComparisonHarness.recommend(report)).append('\n');
        } else {
            text.append("Jev live comparison skipped: no TYPESAFE_API_KEY or JEV_API_KEY. No Jev numbers were measured.\n");
        }
        return text.toString();
    }
}
