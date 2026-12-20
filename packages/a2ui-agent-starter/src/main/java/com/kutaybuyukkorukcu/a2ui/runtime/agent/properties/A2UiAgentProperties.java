package com.kutaybuyukkorukcu.a2ui.runtime.agent.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "a2ui.agent")
public class A2UiAgentProperties {

    /**
     * When false, this module leaves the compose runtime unwrapped.
     */
    private boolean enabled = true;

    /**
     * Maximum host-tool executions on the facts hop for one stream request.
     */
    private int maxToolRounds = 4;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxToolRounds() {
        return maxToolRounds;
    }

    public void setMaxToolRounds(int maxToolRounds) {
        this.maxToolRounds = maxToolRounds;
    }
}
