package com.kutaybuyukkorukcu.a2ui.showcase.config;

import java.util.List;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.part.StreamingParts;
import org.springframework.ai.chat.messages.part.ToolCallPart;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;

/**
 * Returns one fixed tool call per compose hop. Hop 1 is {@code generateA2Ui}
 * with empty arguments. Hop 2 is {@code renderA2Ui} with a catalog-valid
 * intake surface the Vite demo can submit. Spring AI runs the callback,
 * including {@code returnDirect}, the same way a provider chat model would
 * after a tool-call response.
 */
final class ScriptedSurfaceChatModel implements ChatModel {

    static final String SURFACE_TEXT = "Keyless showcase";

    static final String GENERATE_TOOL = "generateA2Ui";

    static final String RENDER_TOOL = "renderA2Ui";

    /**
     * Fixed planner answer for the keyless profile. The tree is an intake the
     * demo walkthrough can submit: notes, rollback, risk, and {@code submit_change}.
     * Case-known {@code service}, {@code changeType}, and {@code summary} sit in
     * {@code data} so action context paths resolve.
     */
    static final String RENDER_ARGUMENTS = """
            {"surfaceId":"main","root":"root","components":[\
            {"id":"root","component":"Column","children":["title","notesField","rollbackField","riskField","submitBtn"],"justify":"start"},\
            {"id":"title","component":"Text","text":"%s"},\
            {"id":"notesField","component":"TextField","label":"Notes","value":{"@path":"/notes"},"variant":"longText"},\
            {"id":"rollbackField","component":"TextField","label":"Rollback window","value":{"@path":"/rollback"},"variant":"shortText"},\
            {"id":"riskField","component":"TextField","label":"Extra risk","value":{"@path":"/risk"},"variant":"longText"},\
            {"id":"submitBtn","component":"Button","child":"submitBtnText","variant":"primary","action":{"event":{"name":"submit_change","context":{"service":{"@path":"/service"},"changeType":{"@path":"/changeType"},"summary":{"@path":"/summary"},"notes":{"@path":"/notes"},"rollback":{"@path":"/rollback"},"risk":{"@path":"/risk"}}}}},\
            {"id":"submitBtnText","component":"Text","text":"Submit for review"}\
            ],"data":{"service":"payments-api","changeType":"migration","summary":"mig-311 schema migration on payments-api","notes":"","rollback":"","risk":""}}\
            """.formatted(SURFACE_TEXT).replace("\n", "");

    private final ToolCallingManager toolCallingManager;

    ScriptedSurfaceChatModel(ToolCallingManager toolCallingManager) {
        this.toolCallingManager = toolCallingManager;
    }

    @Override
    public ChatOptions getOptions() {
        return OpenAiChatOptions.builder().model("scripted").build();
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        String toolName = singleToolName(prompt);
        if (GENERATE_TOOL.equals(toolName)) {
            return Flux.error(new UnsupportedOperationException(
                    "Scripted showcase model does not stream the primary hop"));
        }
        String arguments = argumentsFor(toolName);
        AssistantMessage.ToolCall toolCall = new AssistantMessage.ToolCall(
                "scripted-" + toolName, "function", toolName, arguments);
        ToolCallPart part = (ToolCallPart) StreamingParts.complete(ToolCallPart.of(toolCall), 0);
        AssistantMessage assistant = AssistantMessage.builder()
                .content("")
                .parts(List.of(part))
                .build();
        return Flux.just(new ChatResponse(List.of(new Generation(assistant))));
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        String toolName = singleToolName(prompt);
        String arguments = argumentsFor(toolName);
        AssistantMessage assistant = AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(
                        "scripted-" + toolName, "function", toolName, arguments)))
                .build();
        ChatResponse scripted = new ChatResponse(List.of(new Generation(assistant)));
        ToolExecutionResult executed = toolCallingManager.executeToolCalls(prompt, scripted);
        if (!executed.returnDirect()) {
            throw new IllegalStateException(
                    "Scripted showcase model expected returnDirect for " + toolName);
        }
        return ChatResponse.builder()
                .from(scripted)
                .generations(ToolExecutionResult.buildGenerations(executed))
                .build();
    }

    private static String argumentsFor(String toolName) {
        if (GENERATE_TOOL.equals(toolName)) {
            return "{}";
        }
        if (RENDER_TOOL.equals(toolName)) {
            return RENDER_ARGUMENTS;
        }
        throw new IllegalStateException("Scripted showcase model has no arguments for tool " + toolName);
    }

    private static String singleToolName(Prompt prompt) {
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions options)) {
            throw new IllegalStateException("Scripted showcase model expected tool-calling options");
        }
        List<ToolCallback> callbacks = options.getToolCallbacks();
        if (callbacks == null || callbacks.size() != 1) {
            int count = callbacks == null ? 0 : callbacks.size();
            throw new IllegalStateException(
                    "Scripted showcase model expected one tool callback, got " + count);
        }
        return callbacks.get(0).getToolDefinition().name();
    }
}
