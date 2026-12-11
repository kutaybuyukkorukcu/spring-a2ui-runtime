package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.jackson;

import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiErrorResponse;
import com.kutaybuyukkorukcu.a2ui.runtime.protocol.A2UiMessage;
import java.lang.reflect.Type;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;

/**
 * Jackson 2 converter for A2UI wire response bodies only. Registered ahead of Boot 4's Jackson 3
 * converter without removing it.
 */
public final class A2UiWireHttpMessageConverter extends MappingJackson2HttpMessageConverter {

    public A2UiWireHttpMessageConverter(A2UiWireObjectMapper wireObjectMapper) {
        super(wireObjectMapper);
    }

    @Override
    public boolean canRead(Class<?> clazz, MediaType mediaType) {
        return false;
    }

    @Override
    public boolean canRead(Type type, Class<?> contextClass, MediaType mediaType) {
        return false;
    }

    @Override
    public boolean canWrite(Class<?> clazz, MediaType mediaType) {
        return supportsWireType(clazz);
    }

    private static boolean supportsWireType(Class<?> clazz) {
        if (A2UiMessage.class.isAssignableFrom(clazz) || A2UiErrorResponse.class.isAssignableFrom(clazz)) {
            return true;
        }
        if (List.class.isAssignableFrom(clazz)) {
            return true;
        }
        return false;
    }
}