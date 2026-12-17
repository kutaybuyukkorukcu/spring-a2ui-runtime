package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.anthropic.backends.AnthropicBackend;
import com.anthropic.client.AnthropicClientImpl;
import com.anthropic.core.ClientOptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.anthropic.http.okhttp.SpringAiAnthropicHttpClient;
import org.springframework.ai.chat.client.ChatClient;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Local Anthropic Messages API that answers each hop with the tool that hop registered.
 * Planner replies stream {@code input_json_delta} fragments the way Spring AI 2.1 marks partial.
 */
final class AnthropicDynamicComposeFixture implements AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpServer server;
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private volatile boolean omitData;

    private AnthropicDynamicComposeFixture(HttpServer server) {
        this.server = server;
    }

    static AnthropicDynamicComposeFixture start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            AnthropicDynamicComposeFixture fixture = new AnthropicDynamicComposeFixture(server);
            server.createContext(
                    "/",
                    exchange -> {
                        String request =
                                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                        fixture.bodies.add(request);
                        boolean stream = JSON.readTree(request).path("stream").asBoolean(false);
                        String payload = stream ? fixture.streamResponseFor(request) : fixture.responseFor(request);
                        byte[] response = payload.getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders()
                                .set(
                                        "Content-Type",
                                        stream ? "text/event-stream; charset=utf-8" : "application/json");
                        exchange.sendResponseHeaders(200, response.length);
                        try (OutputStream output = exchange.getResponseBody()) {
                            output.write(response);
                        }
                        exchange.close();
                    });
            server.start();
            return fixture;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    void omitData(boolean omitData) {
        this.omitData = omitData;
    }

    void clearBodies() {
        bodies.clear();
    }

    List<String> bodies() {
        return bodies;
    }

    ChatClient.Builder chatClientBuilder() {
        String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        AnthropicBackend backend =
                AnthropicBackend.builder().baseUrl(baseUrl).apiKey("test-key").build();
        AnthropicChatModel model =
                AnthropicChatModel.builder()
                        .anthropicClient(
                                new AnthropicClientImpl(
                                        ClientOptions.builder()
                                                .baseUrl(baseUrl)
                                                .httpClient(
                                                        SpringAiAnthropicHttpClient.builder()
                                                                .backend(backend)
                                                                .build())
                                                .build()))
                        .build();
        return ChatClient.builder(model);
    }

    static String registeredToolName(String requestBody) {
        try {
            JsonNode root = JSON.readTree(requestBody);
            JsonNode toolChoice = root.path("tool_choice");
            assertThat(toolChoice.path("type").asText()).isNotEqualTo("tool");
            JsonNode tools = root.path("tools");
            assertThat(tools.isArray()).isTrue();
            assertThat(tools).hasSize(1);
            return tools.get(0).path("name").asText();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private String responseFor(String requestBody) {
        String toolName = registeredToolName(requestBody);
        if ("renderA2Ui".equals(toolName)) {
            return anthropicToolUse("toolu_render", "renderA2Ui", renderInputJson());
        }
        return anthropicToolUse("toolu_generate", "generateA2Ui", "{}");
    }

    private String streamResponseFor(String requestBody) {
        try {
            String toolName = registeredToolName(requestBody);
            if ("renderA2Ui".equals(toolName)) {
                return anthropicStreamToolUse(
                        "msg_toolu_render", "toolu_render", "renderA2Ui", renderInputJson());
            }
            return anthropicStreamToolUse("msg_toolu_generate", "toolu_generate", "generateA2Ui", "{}");
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String renderInputJson() {
        String data = omitData ? "" : ",\"data\":{\"metric\":\"42\"}";
        return """
                {"surfaceId":"planner-surface","root":"root","components":[{"id":"root","component":"Column","children":["title"],"justify":"start"},{"id":"title","component":"Text","text":"KPI","variant":"body"}]%s}
                """
                .formatted(data)
                .trim();
    }

    private static String anthropicStreamToolUse(
            String messageId, String toolId, String name, String inputObjectJson) throws IOException {
        String partialJson = JSON.writeValueAsString(inputObjectJson);
        return """
                event: message_start
                data: {"type":"message_start","message":{"id":"%s","type":"message","role":"assistant","model":"claude-sonnet-4-20250514","content":[],"stop_reason":null,"stop_sequence":null,"usage":{"input_tokens":1,"output_tokens":1}}}

                event: content_block_start
                data: {"type":"content_block_start","index":0,"content_block":{"type":"tool_use","id":"%s","name":"%s","input":{}}}

                event: content_block_delta
                data: {"type":"content_block_delta","index":0,"delta":{"type":"input_json_delta","partial_json":%s}}

                event: content_block_stop
                data: {"type":"content_block_stop","index":0}

                event: message_delta
                data: {"type":"message_delta","delta":{"stop_reason":"tool_use","stop_sequence":null},"usage":{"output_tokens":1}}

                event: message_stop
                data: {"type":"message_stop"}

                """
                .formatted(messageId, toolId, name, partialJson);
    }

    private static String anthropicToolUse(String id, String name, String inputJson) {
        return """
                {
                  "id": "msg_%s",
                  "type": "message",
                  "role": "assistant",
                  "model": "claude-sonnet-4-20250514",
                  "stop_reason": "tool_use",
                  "content": [{
                    "type": "tool_use",
                    "id": "%s",
                    "name": "%s",
                    "input": %s
                  }],
                  "usage": {"input_tokens": 1, "output_tokens": 1}
                }
                """
                .formatted(id, id, name, inputJson.trim());
    }
}
