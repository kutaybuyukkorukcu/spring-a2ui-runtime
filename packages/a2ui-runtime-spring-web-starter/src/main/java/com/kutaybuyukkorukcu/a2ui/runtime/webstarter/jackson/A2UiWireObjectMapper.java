package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.jackson;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiJacksonModule;

/**
 * Jackson 2 {@link ObjectMapper} for A2UI wire envelopes and SSE payloads only. This is not a
 * replacement for the host application's default JSON mapper (Boot 4 uses Jackson 3 for MVC).
 */
public final class A2UiWireObjectMapper extends ObjectMapper {

    public A2UiWireObjectMapper() {
        super();
        registerModule(new A2UiJacksonModule());
        configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }
}