package com.kutaybuyukkorukcu.a2ui.experimental.decision;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class OpenAiHttpDecisionClientTest {

    @Test
    void mapsChoiceAnswerFromDecisionsApi() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/decisions", exchange -> {
            byte[] response = """
                    {"model":"gpt-6-luna","answers":[{"type":"choice","name":"pick","choice":"assemble:ops-approval","probabilities":[{"value":"assemble:ops-approval","probability":0.97},{"value":"compose","probability":0.03}],"confidence":0.97}],"usage":{"input_tokens":120,"output_tokens":0}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            OpenAiHttpDecisionClient client = new OpenAiHttpDecisionClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "test-key", "gpt-6-luna");
            DecisionPick pick = client.choose(
                    "submit_change accepted",
                    "Next surface path?",
                    List.of(
                            new ChoiceOption("assemble:ops-approval", "Known approval tree"),
                            new ChoiceOption("compose", "Unknown structure")));
            assertThat(pick.value()).isEqualTo("assemble:ops-approval");
            assertThat(pick.probability()).isEqualTo(0.97);
            assertThat(pick.inputTokens()).isEqualTo(120);
            assertThat(pick.outputTokens()).isEqualTo(0);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void mapsPredicateProbabilityToYesNo() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/decisions", exchange -> {
            byte[] response = """
                    {"model":"gpt-6-luna","answers":[{"type":"predicate","name":"pick","probability":0.12}],"usage":{"input_tokens":40,"output_tokens":0}}
                    """.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, response.length);
            exchange.getResponseBody().write(response);
            exchange.close();
        });
        server.start();
        try {
            OpenAiHttpDecisionClient client = new OpenAiHttpDecisionClient(
                    "http://127.0.0.1:" + server.getAddress().getPort(), "test-key", "gpt-6-luna");
            DecisionPick pick = client.yesNo("empty submit_change context", "Should this action be accepted?");
            assertThat(pick.value()).isEqualTo("deny");
            assertThat(pick.probability()).isEqualTo(0.12);
        } finally {
            server.stop(0);
        }
    }
}
