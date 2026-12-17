package com.kutaybuyukkorukcu.a2ui.runtime.webstarter.runtime;

import com.kutaybuyukkorukcu.a2ui.runtime.webstarter.prompt.A2UiPromptContext;
import org.springframework.ai.chat.client.ChatClient;

/**
 * Generation-mode adapter: template fill vs dynamic two-hop. The compose module owns
 * the ChatClient hop, lifecycle collector, and fail-fast.
 *
 * @apiNote internal — not a host SPI; remains public until a major version.
 */
public interface GenerationModeAdapter {

    GeneratedSurface generate(
            ChatClient chatClient,
            A2UiPromptContext promptContext,
            A2UiRuntimeEventCollector collector);

    String missingSurfaceMessage();
}
