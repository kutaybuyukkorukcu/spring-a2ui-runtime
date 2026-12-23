package com.kutaybuyukkorukcu.a2ui.runtime.agent.support;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
 * Scripted model for the facts hop and the two compose hops. Records user text
 * so tests can see that tool results reached compose.
 */
public final class FactsThenComposeChatModel implements ChatModel {

    static final String RENDER_ARGUMENTS = "{"
            + "\"surfaceId\":\"main\","
            + "\"root\":\"root\","
            + "\"components\":["
            + "{\"id\":\"root\",\"component\":\"Column\",\"children\":[\"title\"],\"justify\":\"start\"},"
            + "{\"id\":\"title\",\"component\":\"Text\",\"text\":\"Stock card\"}"
            + "]}";

    private final List<String> hopOrder = new CopyOnWriteArrayList<>();
    private final List<String> composeUserPrompts = new CopyOnWriteArrayList<>();
    private final List<String> toolNamesSeenOnFactsHop = new CopyOnWriteArrayList<>();

    public List<String> hopOrder() {
        return List.copyOf(hopOrder);
    }

    public List<String> composeUserPrompts() {
        return List.copyOf(composeUserPrompts);
    }

    public List<String> toolNamesSeenOnFactsHop() {
        return List.copyOf(toolNamesSeenOnFactsHop);
    }

    @Override
    public ChatOptions getOptions() {
        return ToolCallingChatOptions.builder().model("scripted-facts").build();
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        List<String> tools = toolNames(prompt);
        if (tools.contains("generateA2Ui") || tools.contains("lookupStock")) {
            return Flux.error(new UnsupportedOperationException(
                    "streaming is not supported"));
        }
        hopOrder.add("renderA2Ui");
        composeUserPrompts.add(prompt.getContents());
        return Flux.just(toolCallResponse("renderA2Ui", RENDER_ARGUMENTS, true));
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        List<String> tools = toolNames(prompt);
        if (tools.contains("lookupStock")) {
            toolNamesSeenOnFactsHop.clear();
            toolNamesSeenOnFactsHop.addAll(tools);
            hopOrder.add("lookupStock-hop");
            if (hasToolResponse(prompt)) {
                return textResponse("sku A1 has qty 4 on hand");
            }
            return toolCallResponse("lookupStock", "{}", false);
        }
        if (tools.contains("generateA2Ui")) {
            hopOrder.add("generateA2Ui");
            composeUserPrompts.add(prompt.getContents());
            return toolCallResponse("generateA2Ui", "{}", false);
        }
        if (tools.contains("renderA2Ui")) {
            hopOrder.add("renderA2Ui");
            composeUserPrompts.add(prompt.getContents());
            return toolCallResponse("renderA2Ui", RENDER_ARGUMENTS, false);
        }
        throw new IllegalStateException("Scripted facts model saw tools " + tools);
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
