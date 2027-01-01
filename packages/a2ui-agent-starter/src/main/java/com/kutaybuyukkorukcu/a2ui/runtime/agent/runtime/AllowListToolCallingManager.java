package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallDecisions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.definition.ToolDefinition;

/**
 * Delegates to the host {@link ToolCallingManager} and refuses any tool name
 * that is not on {@code a2ui.agent.tools}. Confirmation, limits, and
 * observations stay on the host manager. Resolution fallback cannot run an
 * unlisted tool.
 */
final class AllowListToolCallingManager implements ToolCallingManager {

    private final ToolCallingManager delegate;
    private final Set<String> allowedNames;

    AllowListToolCallingManager(ToolCallingManager delegate, Set<String> allowedNames) {
        this.delegate = delegate;
        this.allowedNames = Set.copyOf(allowedNames);
    }

    @Override
    public List<ToolDefinition> resolveToolDefinitions(ToolCallingChatOptions chatOptions) {
        List<ToolDefinition> resolved = delegate.resolveToolDefinitions(chatOptions);
        List<ToolDefinition> allowed = new ArrayList<>();
        for (ToolDefinition definition : resolved) {
            if (allowedNames.contains(definition.name())) {
                allowed.add(definition);
            }
        }
        return List.copyOf(allowed);
    }

    @Override
    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse chatResponse) {
        rejectUnlisted(chatResponse);
        return delegate.executeToolCalls(prompt, chatResponse);
    }

    @Override
    public ToolExecutionResult executeToolCalls(
            Prompt prompt, ChatResponse chatResponse, ToolCallDecisions decisions) {
        rejectUnlisted(chatResponse);
        return delegate.executeToolCalls(prompt, chatResponse, decisions);
    }

    private void rejectUnlisted(ChatResponse chatResponse) {
        if (chatResponse == null || !chatResponse.hasToolCalls()) {
            return;
        }
        for (Generation generation : chatResponse.getResults()) {
            if (generation.getOutput() == null || generation.getOutput().getToolCalls() == null) {
                continue;
            }
            for (AssistantMessage.ToolCall toolCall : generation.getOutput().getToolCalls()) {
                if (!allowedNames.contains(toolCall.name())) {
                    throw new IllegalStateException(
                            "No ToolCallback found for tool name: " + toolCall.name());
                }
            }
        }
    }
}
