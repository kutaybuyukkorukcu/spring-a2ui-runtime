package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class JevHttpDecisionClientTest {

    @Test
    void mapsChoiceAnswerFromSystemOne() throws Exception {
        AtomicReference<String> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/systemone", exchange -> {
            body.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] response = """
                    {"model":"jev-1.16.0","answers":{"pick":{"type":"choice","choice":"compose","confidence":0.91,"probabilities":{"assemble:case-brief":0.09,"compose":0.91}}},"usage":{"input_tokens":80,"output_tokens":12}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            JevHttpDecisionClient client = new JevHttpDecisionClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "test-key", "jev-1.16.0");
            DecisionPick pick = client.choose(
                    "unknown facts remain",
                    "Which path?",
                    List.of(
                            new ChoiceOption("assemble:case-brief", "Known brief"),
                            new ChoiceOption("compose", "Unknown structure")));
            assertThat(pick.value()).isEqualTo("compose");
            assertThat(pick.probability()).isEqualTo(0.91);
            assertThat(pick.inputTokens()).isEqualTo(80);
            assertThat(body.get()).contains("\"type\":\"choice\"");
            assertThat(body.get()).contains("jev-1.16.0");
        } finally {
            server.stop(0);
        }
    }
}
