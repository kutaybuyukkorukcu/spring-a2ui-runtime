package com.kutaybuyukkorukcu.a2ui.runtime.agent.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.error.A2UiErrorCode;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.A2UiSurfaceRequest;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.model.SurfaceExecutionException;
import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime.A2UiRuntimeEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import io.micrometer.observation.ObservationRegistry;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.DefaultChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.MemoryAdvisor;
import org.springframework.ai.chat.client.advisor.api.ToolAdvisor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.model.tool.DefaultToolCallingManager;
import org.springframework.ai.model.tool.ToolCallConfirmationPolicy;
import org.springframework.ai.model.tool.ToolCallLimitBehavior;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionEligibilityChecker;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.beans.factory.ObjectProvider;

/**
 * One ChatClient hop that may call host tools, then writes the gathered facts onto
 * the surface request context the compose path already reads.
 */
public final class A2UiFactsHop {

    static final String FACTS_HEADER = "World facts:";

    private final ChatClient.Builder chatClientBuilder;
    private final A2UiHostToolCatalog toolCatalog;
    private final int maxToolRounds;
    private final ToolCallingManager uniqueToolCallingManager;
    private final ToolExecutionEligibilityChecker uniqueEligibilityChecker;
    private final ObjectProvider<ToolCallingManager> toolCallingManagers;
    private final ObjectProvider<ToolExecutionEligibilityChecker> eligibilityCheckers;

    public A2UiFactsHop(
            ChatClient.Builder chatClientBuilder,
            A2UiHostToolCatalog toolCatalog,
            int maxToolRounds) {
        this(chatClientBuilder, toolCatalog, maxToolRounds, (ToolCallingManager) null, null);
    }

    public A2UiFactsHop(
            ChatClient.Builder chatClientBuilder,
            A2UiHostToolCatalog toolCatalog,
            int maxToolRounds,
            ToolCallingManager uniqueToolCallingManager,
            ToolExecutionEligibilityChecker uniqueEligibilityChecker) {
        this.chatClientBuilder = chatClientBuilder;
        this.toolCatalog = toolCatalog;
        this.maxToolRounds = Math.max(1, maxToolRounds);
        this.uniqueToolCallingManager = uniqueToolCallingManager;
        this.uniqueEligibilityChecker = uniqueEligibilityChecker;
        this.toolCallingManagers = null;
        this.eligibilityCheckers = null;
    }

    public A2UiFactsHop(
            ChatClient.Builder chatClientBuilder,
            A2UiHostToolCatalog toolCatalog,
            int maxToolRounds,
            ObjectProvider<ToolCallingManager> toolCallingManagers,
            ObjectProvider<ToolExecutionEligibilityChecker> eligibilityCheckers) {
        this.chatClientBuilder = chatClientBuilder;
        this.toolCatalog = toolCatalog;
        this.maxToolRounds = Math.max(1, maxToolRounds);
        this.uniqueToolCallingManager = null;
        this.uniqueEligibilityChecker = null;
        this.toolCallingManagers = toolCallingManagers;
        this.eligibilityCheckers = eligibilityCheckers;
    }

    public A2UiSurfaceRequest enrich(
            A2UiSurfaceRequest request,
            String requestId,
            boolean lifecycleEvents,
            Consumer<A2UiRuntimeEvent> progress) {
        List<ToolCallback> hostTools = toolCatalog.hostTools();
        if (hostTools.isEmpty()) {
            return request;
        }
        List<String> toolResults = new ArrayList<>();
        AtomicInteger rounds = new AtomicInteger();
        List<ToolCallback> bounded = new ArrayList<>();
        Set<String> allowedNames = new LinkedHashSet<>();
        for (ToolCallback tool : hostTools) {
            allowedNames.add(tool.getToolDefinition().name());
            bounded.add(new BoundedProgressToolCallback(
                    tool, rounds, maxToolRounds, toolResults, requestId, lifecycleEvents, progress));
        }
        String summary;
        try {
            ChatClient client = chatClientBuilder.clone().build();
            ChatClient.ChatClientRequestSpec prompt = client.prompt();
            bindAllowListedTools(
                    prompt, allowedNames, uniqueManager(), uniqueChecker());
            summary = prompt
                    .system("""
                            You gather world facts for a UI compose step.
                            Call the host tools you need. Do not invent values the tools can return.
                            Do not emit A2UI JSON, tool schemas, or UI layout.
                            After the tools return, reply with a short factual summary only.
                            """)
                    .user(userPrompt(request))
                    .tools(bounded.toArray())
                    .call()
                    .content();
        } catch (RuntimeException ex) {
            throw wrapFailure(ex, "Host tool facts hop failed: ");
        }
        String facts = formatFacts(toolResults, summary);
        if (facts.isBlank()) {
            return request;
        }
        return withInstructions(request, facts);
    }

    /**
     * Closes the facts-hop prompt to {@code a2ui.agent.tools}. Builder default
     * tools are dropped because Spring AI request {@code tools()} adds to that
     * list. The host {@code ToolCallingAdvisor} is replaced with one that wraps
     * the host manager. The manager comes from that advisor when the cloned
     * prompt already has one, else from a manager the host bound to the
     * builder, else from the unique {@code ToolCallingManager} bean, else from
     * the builder. Confirmation, limits, and observations stay on that manager.
     * Resolution fallback and advisor-added tools cannot run a name outside the
     * allow-list.
     */
    static void bindAllowListedTools(
            ChatClient.ChatClientRequestSpec prompt,
            Set<String> allowedNames) {
        bindAllowListedTools(prompt, allowedNames, null, null);
    }

    static void bindAllowListedTools(
            ChatClient.ChatClientRequestSpec prompt,
            Set<String> allowedNames,
            ToolCallingManager uniqueToolCallingManager,
            ToolExecutionEligibilityChecker uniqueEligibilityChecker) {
        DefaultChatClient.DefaultChatClientRequestSpec spec = requireDefaultSpec(prompt);
        spec.getToolCallbacks().clear();
        spec.getToolCallbackProviders().clear();
        ToolCallingAdvisor.Builder<?> hostAdvisorBuilder = hostToolAdvisorBuilder(spec);
        int toolOrder = hostAdvisorBuilder == null
                ? ToolCallingAdvisor.DEFAULT_ORDER
                : hostAdvisorBuilder.getAdvisorOrder();
        ToolCallingAdvisor hostAdvisor = null;
        for (Advisor advisor : spec.getAdvisors()) {
            if (advisor instanceof ToolCallingAdvisor toolCallingAdvisor) {
                toolOrder = toolCallingAdvisor.getOrder();
                hostAdvisor = toolCallingAdvisor;
            }
        }
        spec.getAdvisors().removeIf(ToolAdvisor.class::isInstance);
        boolean memoryInsideLoop = false;
        for (Advisor advisor : spec.getAdvisors()) {
            if (advisor instanceof MemoryAdvisor && advisor.getOrder() > toolOrder) {
                memoryInsideLoop = true;
                break;
            }
        }
        ToolCallingManager builderManager = hostToolCallingManager(hostAdvisorBuilder);
        ToolCallingManager manager = hostAdvisor != null
                ? managerFromAdvisor(hostAdvisor)
                : hostBoundManager(builderManager, uniqueToolCallingManager, spec)
                        ? builderManager
                        : uniqueToolCallingManager != null
                                ? uniqueToolCallingManager
                                : builderManager;
        ToolCallingAdvisor.Builder<?> advisorBuilder = ToolCallingAdvisor.builder()
                .toolCallingManager(new AllowListToolCallingManager(manager, allowedNames))
                .advisorOrder(toolOrder);
        ToolExecutionEligibilityChecker builderChecker = hostAdvisorBuilder == null
                ? null
                : hostAdvisorBuilder.getToolExecutionEligibilityChecker();
        ToolExecutionEligibilityChecker checker = hostAdvisor != null
                ? checkerFromAdvisor(hostAdvisor)
                : hostBoundChecker(builderChecker)
                        ? builderChecker
                        : uniqueEligibilityChecker != null
                                ? uniqueEligibilityChecker
                                : builderChecker;
        if (checker != null) {
            advisorBuilder.toolExecutionEligibilityChecker(checker);
        }
        if (memoryInsideLoop || (hostAdvisor != null && !conversationHistoryEnabled(hostAdvisor))) {
            advisorBuilder.disableInternalConversationHistory();
        }
        spec.getAdvisors().add(advisorBuilder.build());
    }

    private ToolCallingManager uniqueManager() {
        if (toolCallingManagers != null) {
            return toolCallingManagers.getIfUnique();
        }
        return uniqueToolCallingManager;
    }

    private ToolExecutionEligibilityChecker uniqueChecker() {
        if (eligibilityCheckers != null) {
            return eligibilityCheckers.getIfUnique();
        }
        return uniqueEligibilityChecker;
    }

    private static boolean hostBoundManager(
            ToolCallingManager builderManager,
            ToolCallingManager uniqueToolCallingManager,
            DefaultChatClient.DefaultChatClientRequestSpec spec) {
        if (builderManager == null || builderManager == uniqueToolCallingManager) {
            return builderManager != null && builderManager == uniqueToolCallingManager;
        }
        return !chatClientBuilderDefaultManager(builderManager, spec);
    }

    private static boolean hostBoundChecker(ToolExecutionEligibilityChecker builderChecker) {
        return builderChecker != null && builderChecker != defaultEligibilityChecker();
    }

    private static boolean chatClientBuilderDefaultManager(
            ToolCallingManager manager, DefaultChatClient.DefaultChatClientRequestSpec spec) {
        if (!(manager instanceof DefaultToolCallingManager)) {
            return false;
        }
        try {
            if (fieldFrom(manager, DefaultToolCallingManager.class, "toolCallbackResolver")
                    != staticField(DefaultToolCallingManager.class, "DEFAULT_TOOL_CALLBACK_RESOLVER")) {
                return false;
            }
            if (fieldFrom(manager, DefaultToolCallingManager.class, "toolExecutionExceptionProcessor")
                    != staticField(
                            DefaultToolCallingManager.class, "DEFAULT_TOOL_EXECUTION_EXCEPTION_PROCESSOR")) {
                return false;
            }
            if ((Boolean) fieldFrom(manager, DefaultToolCallingManager.class, "resolutionFallbackEnabled")) {
                return false;
            }
            if (fieldFrom(manager, DefaultToolCallingManager.class, "toolCallConfirmationPolicy")
                    != ToolCallConfirmationPolicy.fromToolMetadata()) {
                return false;
            }
            if (fieldFrom(manager, DefaultToolCallingManager.class, "observationConvention")
                    != staticField(DefaultToolCallingManager.class, "DEFAULT_OBSERVATION_CONVENTION")) {
                return false;
            }
            ObservationRegistry managerRegistry =
                    (ObservationRegistry) fieldFrom(manager, DefaultToolCallingManager.class, "observationRegistry");
            ObservationRegistry clientRegistry =
                    (ObservationRegistry) fieldFrom(spec, spec.getClass(), "observationRegistry");
            if (managerRegistry != clientRegistry && managerRegistry != ObservationRegistry.NOOP) {
                return false;
            }
            return defaultLimits(fieldFrom(manager, DefaultToolCallingManager.class, "toolCallLimits"));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(
                    "Facts hop could not read the ChatClient.Builder ToolCallingManager",
                    ex);
        }
    }

    private static boolean defaultLimits(Object limits) throws ReflectiveOperationException {
        Class<?> type = limits.getClass();
        if ((Integer) fieldFrom(limits, type, "defaultMaxCallsPerTool")
                != DefaultToolCallingManager.DEFAULT_MAX_CALLS_PER_TOOL) {
            return false;
        }
        if ((Integer) fieldFrom(limits, type, "maxTotalToolCalls")
                != DefaultToolCallingManager.DEFAULT_MAX_TOTAL_TOOL_CALLS) {
            return false;
        }
        if (!((Map<?, ?>) fieldFrom(limits, type, "maxCallsPerTool")).isEmpty()) {
            return false;
        }
        if (!((Collection<?>) fieldFrom(limits, type, "toolsExcludedFromLimit")).isEmpty()) {
            return false;
        }
        return fieldFrom(limits, type, "onLimitExceeded") == ToolCallLimitBehavior.THROW;
    }

    private static Object staticField(Class<?> type, String name) throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    private static ToolExecutionEligibilityChecker defaultEligibilityChecker() {
        try {
            Field field = ToolCallingAdvisor.class.getDeclaredField("DEFAULT_TOOL_EXECUTION_ELIGIBILITY_CHECKER");
            field.setAccessible(true);
            return (ToolExecutionEligibilityChecker) field.get(null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(
                    "Facts hop could not read the default ToolExecutionEligibilityChecker",
                    ex);
        }
    }

    private static Object fieldFrom(Object target, Class<?> type, String name)
            throws ReflectiveOperationException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    private static ToolCallingManager managerFromAdvisor(ToolCallingAdvisor advisor) {
        return (ToolCallingManager) fieldFromAdvisor(advisor, "toolCallingManager");
    }

    private static ToolExecutionEligibilityChecker checkerFromAdvisor(ToolCallingAdvisor advisor) {
        return (ToolExecutionEligibilityChecker) fieldFromAdvisor(advisor, "toolExecutionEligibilityChecker");
    }

    private static boolean conversationHistoryEnabled(ToolCallingAdvisor advisor) {
        return (Boolean) fieldFromAdvisor(advisor, "conversationHistoryEnabled");
    }

    private static Object fieldFromAdvisor(ToolCallingAdvisor advisor, String name) {
        try {
            Field field = ToolCallingAdvisor.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(advisor);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(
                    "Facts hop could not read the host ToolCallingAdvisor " + name,
                    ex);
        }
    }

    private static ToolCallingAdvisor.Builder<?> hostToolAdvisorBuilder(
            DefaultChatClient.DefaultChatClientRequestSpec spec) {
        try {
            Field field = DefaultChatClient.DefaultChatClientRequestSpec.class
                    .getDeclaredField("toolCallingAdvisorBuilder");
            field.setAccessible(true);
            return (ToolCallingAdvisor.Builder<?>) field.get(spec);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(
                    "Facts hop could not read the host ChatClient tool-calling advisor",
                    ex);
        }
    }

    private static ToolCallingManager hostToolCallingManager(
            ToolCallingAdvisor.Builder<?> hostAdvisorBuilder) {
        if (hostAdvisorBuilder != null) {
            try {
                Method getter = ToolCallingAdvisor.Builder.class.getDeclaredMethod("getToolCallingManager");
                getter.setAccessible(true);
                ToolCallingManager manager = (ToolCallingManager) getter.invoke(hostAdvisorBuilder);
                if (manager != null) {
                    return manager;
                }
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException(
                        "Facts hop could not read the host ToolCallingManager",
                        ex);
            }
        }
        return DefaultToolCallingManager.builder().resolutionFallbackEnabled(false).build();
    }

    private static DefaultChatClient.DefaultChatClientRequestSpec requireDefaultSpec(
            ChatClient.ChatClientRequestSpec prompt) {
        if (!(prompt instanceof DefaultChatClient.DefaultChatClientRequestSpec spec)) {
            throw new IllegalStateException(
                    "Facts hop requires Spring AI's default ChatClient so ChatClient.Builder default tools can be removed");
        }
        return spec;
    }

    static String userPrompt(A2UiSurfaceRequest request) {
        StringBuilder prompt = new StringBuilder();
        prompt.append(request.content() == null ? "" : request.content());
        if (request.context() != null && request.context().instructions() != null
                && !request.context().instructions().isBlank()) {
            prompt.append("\n\nContext: ").append(request.context().instructions());
        }
        return prompt.toString();
    }

    static String formatFacts(List<String> toolResults, String summary) {
        StringBuilder facts = new StringBuilder();
        if (toolResults != null && !toolResults.isEmpty()) {
            facts.append(FACTS_HEADER);
            for (String result : toolResults) {
                facts.append('\n').append(result);
            }
        }
        if (summary != null && !summary.isBlank()) {
            if (!facts.isEmpty()) {
                facts.append('\n');
            } else {
                facts.append(FACTS_HEADER).append('\n');
            }
            facts.append(summary.trim());
        }
        return facts.toString().trim();
    }

    static RuntimeException wrapFailure(RuntimeException ex, String prefix) {
        SurfaceExecutionException surface = findSurfaceFailure(ex);
        if (surface != null) {
            return surface;
        }
        return new SurfaceExecutionException(
                prefix + ex.getMessage(),
                A2UiErrorCode.TRANSFORM_FAILED.code(),
                null);
    }

    static SurfaceExecutionException findSurfaceFailure(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof SurfaceExecutionException surface) {
                return surface;
            }
            current = current.getCause();
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    static A2UiSurfaceRequest withInstructions(A2UiSurfaceRequest request, String facts) {
        A2UiSurfaceRequest.Context existing = request.context();
        String instructions = facts;
        if (existing != null && existing.instructions() != null && !existing.instructions().isBlank()) {
            instructions = existing.instructions().trim() + "\n" + facts;
        }
        A2UiSurfaceRequest.Context context = new A2UiSurfaceRequest.Context(
                existing == null ? null : existing.intent(),
                existing == null ? null : existing.preferredComponents(),
                instructions);
        return new A2UiSurfaceRequest(
                request.content(),
                context,
                request.a2uiClientCapabilities(),
                request.metadata());
    }

    private static final class BoundedProgressToolCallback implements ToolCallback {

        private final ToolCallback delegate;
        private final AtomicInteger rounds;
        private final int maxToolRounds;
        private final List<String> toolResults;
        private final String requestId;
        private final boolean lifecycleEvents;
        private final Consumer<A2UiRuntimeEvent> progress;

        private BoundedProgressToolCallback(
                ToolCallback delegate,
                AtomicInteger rounds,
                int maxToolRounds,
                List<String> toolResults,
                String requestId,
                boolean lifecycleEvents,
                Consumer<A2UiRuntimeEvent> progress) {
            this.delegate = delegate;
            this.rounds = rounds;
            this.maxToolRounds = maxToolRounds;
            this.toolResults = toolResults;
            this.requestId = requestId;
            this.lifecycleEvents = lifecycleEvents;
            this.progress = progress;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return delegate.getToolDefinition();
        }

        @Override
        public ToolMetadata getToolMetadata() {
            return delegate.getToolMetadata();
        }

        @Override
        public String call(String toolInput) {
            return call(toolInput, null);
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            int round = rounds.incrementAndGet();
            if (round > maxToolRounds) {
                throw new SurfaceExecutionException(
                        "Host tool facts hop exceeded max tool rounds (" + maxToolRounds + ")",
                        A2UiErrorCode.TRANSFORM_FAILED.code(),
                        null);
            }
            String toolName = delegate.getToolDefinition().name();
            emit(A2UiRuntimeEvent.ToolProgress.PHASE_START, toolName);
            try {
                String result = toolContext == null
                        ? delegate.call(toolInput)
                        : delegate.call(toolInput, toolContext);
                toolResults.add(toolName + ": " + (result == null ? "" : result));
                return result;
            } catch (RuntimeException ex) {
                throw wrapFailure(ex, "Host tool " + toolName + " failed: ");
            } finally {
                emit(A2UiRuntimeEvent.ToolProgress.PHASE_END, toolName);
            }
        }

        private void emit(String phase, String toolName) {
            if (!lifecycleEvents || progress == null) {
                return;
            }
            progress.accept(new A2UiRuntimeEvent.ToolProgress(requestId, toolName, phase));
        }
    }
}
