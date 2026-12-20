package com.kutaybuyukkorukcu.a2ui.experimental.decision.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "a2ui.experimental.decision-models")
public class DecisionModelsProperties {

    /**
     * Opt-in. Default false: adding this jar changes no runtime behavior.
     */
    private boolean enabled = false;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
