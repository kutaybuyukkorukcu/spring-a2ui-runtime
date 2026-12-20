package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;

/**
 * Collects host-registered Spring AI tools and drops compose tools owned by the UI runtime.
 */
public final class A2UiHostToolCatalog {

    private final ApplicationContext applicationContext;

    public A2UiHostToolCatalog(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    public List<ToolCallback> hostTools() {
        Map<String, ToolCallback> byName = new LinkedHashMap<>();
        for (ToolCallback callback : applicationContext.getBeansOfType(ToolCallback.class).values()) {
            put(byName, callback);
        }
        for (ToolCallbackProvider provider : applicationContext.getBeansOfType(ToolCallbackProvider.class).values()) {
            ToolCallback[] callbacks = provider.getToolCallbacks();
            if (callbacks == null) {
                continue;
            }
            for (ToolCallback callback : callbacks) {
                put(byName, callback);
            }
        }
        for (Object bean : applicationContext.getBeansOfType(Object.class).values()) {
            if (bean instanceof ToolCallback || bean instanceof ToolCallbackProvider) {
                continue;
            }
            if (!hasToolMethod(bean)) {
                continue;
            }
            ToolCallback[] callbacks = MethodToolCallbackProvider.builder()
                    .toolObjects(bean)
                    .build()
                    .getToolCallbacks();
            for (ToolCallback callback : callbacks) {
                put(byName, callback);
            }
        }
        return List.copyOf(byName.values());
    }

    private static void put(Map<String, ToolCallback> byName, ToolCallback callback) {
        if (callback == null || callback.getToolDefinition() == null) {
            return;
        }
        String name = callback.getToolDefinition().name();
        if (A2UiComposeToolNames.isComposeTool(name) || byName.containsKey(name)) {
            return;
        }
        byName.put(name, callback);
    }

    static boolean hasToolMethod(Object bean) {
        Class<?> type = AopUtils.getTargetClass(bean);
        if (type.getName().startsWith("com.kutaybuyukkorukcu.a2ui.runtime.webstarter.")) {
            return false;
        }
        if (type.getName().startsWith("org.springframework.")) {
            return false;
        }
        for (Method method : type.getMethods()) {
            if (AnnotationUtils.findAnnotation(method, Tool.class) != null) {
                return true;
            }
        }
        return false;
    }
}
