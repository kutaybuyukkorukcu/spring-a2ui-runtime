package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChatPlannerBaselineTest {

    @Test
    void readsTheChosenOptionFromChatJson() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/chat/completions", exchange -> {
            byte[] response = """
                    {"choices":[{"message":{"content":"{\\"pick\\":\\"compose\\"}"}}],"usage":{"prompt_tokens":90,"completion_tokens":8}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            ChatPlannerBaseline planner = new ChatPlannerBaseline(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "test-key", "gpt-6-luna");
            DecisionPick pick = planner.choose(
                    "unknown facts remain",
                    "Which path?",
                    List.of(
                            new ChoiceOption("assemble:case-brief", "Known brief"),
                            new ChoiceOption("compose", "Unknown structure")));
            assertThat(pick.value()).isEqualTo("compose");
            assertThat(pick.inputTokens()).isEqualTo(90);
            assertThat(pick.outputTokens()).isEqualTo(8);
        } finally {
            server.stop(0);
        }
    }
}
