package com.kutaybuyukkorukcu.a2ui.runtime.agent.properties;

import java.util.ArrayList;
import java.util.List;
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

    /**
     * Host tool names the facts hop may offer to the model. Empty means none.
     */
    private List<String> tools = new ArrayList<>();

    /**
     * {@code ChatModel} bean name for the facts hop. Required when the host
     * registers more than one {@code ChatModel} and does not declare
     * {@code a2UiFactsHopChatModel}.
     */
    private String chatModel;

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

    public List<String> getTools() {
        return tools;
    }

    public void setTools(List<String> tools) {
        this.tools = tools == null ? new ArrayList<>() : tools;
    }

    public String getChatModel() {
        return chatModel;
    }

    public void setChatModel(String chatModel) {
        this.chatModel = chatModel;
    }
}
