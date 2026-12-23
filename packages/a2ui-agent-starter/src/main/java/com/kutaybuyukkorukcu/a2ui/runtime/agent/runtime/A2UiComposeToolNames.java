package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import java.util.Set;

/**
 * Compose tools owned by the UI runtime. The facts hop must not register them.
 */
public final class A2UiComposeToolNames {

    public static final Set<String> ALL = Set.of(
            "generateA2Ui",
            "renderA2Ui",
            "selectTemplate",
            "renderTemplate");

    private A2UiComposeToolNames() {
    }

    public static boolean isComposeTool(String name) {
        return name != null && ALL.contains(name);
    }
}
