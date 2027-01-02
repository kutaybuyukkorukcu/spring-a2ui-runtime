package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.List;

public record ChoiceCase(
        String id,
        Kind kind,
        String evidence,
        String question,
        List<ChoiceOption> options,
        String expected,
        boolean yesNo) {

    public enum Kind {
        PATH,
        FLOW,
        GUARDRAIL
    }
}
