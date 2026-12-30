package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;

/**
 * Collects host-registered Spring AI tools, drops compose tools owned by the UI
 * runtime, and exposes only names on the allow-list.
 */
public final class A2UiHostToolCatalog {

    private static final Logger log = LoggerFactory.getLogger(A2UiHostToolCatalog.class);

    private final ApplicationContext applicationContext;
    private final Set<String> allowedNames;
    private volatile List<ToolCallback> allowedTools;

    public A2UiHostToolCatalog(ApplicationContext applicationContext) {
        this(applicationContext, List.of());
    }

    public A2UiHostToolCatalog(ApplicationContext applicationContext, Collection<String> allowedToolNames) {
        this.applicationContext = applicationContext;
        this.allowedNames = normalize(allowedToolNames);
    }

    /**
     * Resolves host tools, rejects unknown allow-list names, and logs when none
     * are allowed. Auto-configuration calls this after singletons exist so a bad
     * name fails startup.
     */
    public void initialize() {
        hostTools();
    }

    public List<ToolCallback> hostTools() {
        List<ToolCallback> local = allowedTools;
        if (local == null) {
            synchronized (this) {
                local = allowedTools;
                if (local == null) {
                    local = resolve();
                    allowedTools = local;
                }
            }
        }
        return local;
    }

    private List<ToolCallback> resolve() {
        Map<String, ToolCallback> discovered = discover(applicationContext);
        rejectUnknown(allowedNames, discovered.keySet());
        if (allowedNames.isEmpty()) {
            log.warn(
                    "a2ui.agent.enabled=true but a2ui.agent.tools is empty; no host tools are exposed on the facts hop. "
                            + "Set a2ui.agent.tools to the tool names the model may call. Available host tools: {}",
                    availableLabel(discovered.keySet()));
        }
        List<ToolCallback> selected = new ArrayList<>();
        for (String name : allowedNames) {
            selected.add(discovered.get(name));
        }
        return List.copyOf(selected);
    }

    private static Map<String, ToolCallback> discover(ApplicationContext applicationContext) {
        Map<String, ToolCallback> byName = new LinkedHashMap<>();
        for (ToolCallback callback : applicationContext.getBeansOfType(ToolCallback.class, false, false).values()) {
            put(byName, callback);
        }
        for (ToolCallbackProvider provider :
                applicationContext.getBeansOfType(ToolCallbackProvider.class, false, false).values()) {
            ToolCallback[] callbacks = provider.getToolCallbacks();
            if (callbacks == null) {
                continue;
            }
            for (ToolCallback callback : callbacks) {
                put(byName, callback);
            }
        }
        for (String beanName : applicationContext.getBeanDefinitionNames()) {
            if (!applicationContext.isSingleton(beanName) || beanName.startsWith("scopedTarget.")) {
                continue;
            }
            Object bean = applicationContext.getBean(beanName);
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
        return byName;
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

    private static Set<String> normalize(Collection<String> allowedToolNames) {
        Set<String> allowed = new LinkedHashSet<>();
        if (allowedToolNames == null) {
            return allowed;
        }
        for (String name : allowedToolNames) {
            if (name == null) {
                continue;
            }
            String trimmed = name.trim();
            if (!trimmed.isEmpty()) {
                allowed.add(trimmed);
            }
        }
        return allowed;
    }

    private static void rejectUnknown(Set<String> allowed, Set<String> available) {
        List<String> unknown = new ArrayList<>();
        for (String name : allowed) {
            if (!available.contains(name)) {
                unknown.add(name);
            }
        }
        if (unknown.isEmpty()) {
            return;
        }
        throw new IllegalStateException(
                "Unknown a2ui.agent.tools name(s): "
                        + String.join(", ", unknown)
                        + ". Available host tools: "
                        + availableLabel(available));
    }

    private static String availableLabel(Set<String> available) {
        if (available.isEmpty()) {
            return "(none)";
        }
        return String.join(", ", available);
    }
}
