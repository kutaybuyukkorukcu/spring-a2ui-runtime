package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RequestCorrelationServiceTest {

    private final RequestCorrelationService service = new RequestCorrelationService();

    @Test
    void missingHeaderBecomesAGeneratedIdAndAPresentHeaderIsEchoed() {
        String generated = service.resolveRequestId(null);
        String another = service.resolveRequestId(" ");

        assertThat(generated).isNotBlank();
        assertThat(another).isNotBlank().isNotEqualTo(" ").isNotEqualTo(generated);
        assertThat(service.resolveRequestId("req-1")).isEqualTo("req-1");
    }
}
