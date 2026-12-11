package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.*;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionHandler;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service.A2UiActionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = A2UiActionTestConfiguration.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class A2UiActionEndpointIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void shouldHandleUserAction() throws Exception {
        String body = """
                {"version":"1.0","action":{"name":"submit","surfaceId":"main","sourceComponentId":"btn-1","timestamp":"2026-01-01T00:00:00Z","context":{}}}
                """;

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-A2UI-Request-Id", "test-req-1");
        HttpEntity<String> entity = new HttpEntity<>(body, headers);

        ResponseEntity<String> response = restTemplate.postForEntity("/a2ui/actions", entity, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        A2UiEmittedEnvelopeAssert.assertActionBody(response.getBody());
        assertThat(response.getBody()).isEqualTo("[]");
        assertThat(response.getHeaders().getFirst("X-A2UI-Request-Id")).isEqualTo("test-req-1");
    }

    @Test
    void shouldReturnErrorForNullEvent() throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> entity = new HttpEntity<>("{}", headers);

        ResponseEntity<String> response = restTemplate.postForEntity("/a2ui/actions", entity, String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        A2UiEmittedEnvelopeAssert.assertActionBody(response.getBody());
    }
}