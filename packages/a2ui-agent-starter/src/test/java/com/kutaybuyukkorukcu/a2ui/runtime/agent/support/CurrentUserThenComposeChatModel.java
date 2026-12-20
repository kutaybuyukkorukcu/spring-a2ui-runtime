package com.kutaybuyukkorukcu.a2ui.runtime.agent.support;

import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.messages.part.ToolCallPart;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import reactor.core.publisher.Flux;

/**
 * Scripted model: facts hop calls {@code currentUser}, then compose runs
 * {@code generateA2Ui} and {@code renderA2Ui}.
 */
public final class CurrentUserThenComposeChatModel implements ChatModel {

    static final String RENDER_ARGUMENTS = "{"
            + "\"surfaceId\":\"main\","
            + "\"root\":\"root\","
            + "\"components\":["
            + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"],\"justify\":\"start\"},"
            + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Stock card\"}"
            + "]}";

    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().model("scripted-current-user").build();
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        List<String> tools = toolNames(prompt);
        if (tools.contains("generateA2Ui") || tools.contains("currentUser")) {
            return Flux.error(new UnsupportedOperationException("streaming is not supported"));
        }
        return Flux.just(toolCallResponse("renderA2Ui", RENDER_ARGUMENTS, true));
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        List<String> tools = toolNames(prompt);
        if (tools.contains("currentUser")) {
            if (hasToolResponse(prompt)) {
                return textResponse("identified the signed-in user");
            }
            return toolCallResponse("currentUser", "{}", false);
        }
        if (tools.contains("generateA2Ui")) {
            return toolCallResponse("generateA2Ui", "{}", false);
        }
        if (tools.contains("renderA2Ui")) {
            return toolCallResponse("renderA2Ui", RENDER_ARGUMENTS, false);
        }
        throw new IllegalStateException("Scripted current-user model saw tools " + tools);
    }

    private static boolean hasToolResponse(Prompt prompt) {
        for (Message message : prompt.getInstructions()) {
            if (message instanceof ToolResponseMessage) {
                return true;
            }
        }
        return false;
    }

    private static List<String> toolNames(Prompt prompt) {
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)
                || options.getToolCallbacks() == null) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (ToolCallback callback : options.getToolCallbacks()) {
            names.add(callback.getToolDefinition().name());
        }
        return names;
    }

    private static ChatResponse textResponse(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static ChatResponse toolCallResponse(String name, String arguments, boolean completePart) {
        AssistantMessage.ToolCall toolCall =
                new AssistantMessage.ToolCall("scripted-" + name, "function", name, arguments);
        AssistantMessage.Builder builder = AssistantMessage.builder().content("").toolCalls(List.of(toolCall));
        if (completePart) {
            ToolCallPart part = (ToolCallPart) StreamingParts.complete(ToolCallPart.of(toolCall), 0);
            builder.parts(List.of(part));
        }
        return new ChatResponse(List.of(new Generation(builder.build())));
    }
}
