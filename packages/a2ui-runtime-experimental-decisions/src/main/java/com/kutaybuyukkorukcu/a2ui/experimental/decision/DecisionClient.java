package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import java.util.List;

public interface DecisionClient {

    DecisionPick choose(String evidence, String question, List<ChoiceOption> options);

    DecisionPick yesNo(String evidence, String question);
}
