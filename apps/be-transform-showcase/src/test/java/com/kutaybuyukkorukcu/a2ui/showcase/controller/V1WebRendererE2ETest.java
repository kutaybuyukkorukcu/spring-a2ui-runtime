package com.kutaybuyukkorukcu.a2ui.showcase.controller;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

/**
 * Browser check for showcase (:5001) and the Vite demo (:3000).
 * Skipped until a web v1.0 renderer can render a surface and POST an action
 * that validates against renderer_to_agent.json.
 */
@Disabled("""
        apps/fe-a2ui-demo runs @a2ui/react and @a2ui/web_core 0.16.1 (pin 7a776e7a4) and posts \
        version 1.0 action envelopes through MessageProcessor unified outbound. This test stays \
        skipped until ADR 005 confirmation 7 allows Playwright for Java. A manual showcase-plus-Vite \
        check is not this test. @a2ui/react/v0_9 against v1.0 envelopes is not a passing e2e.
        """)
class V1WebRendererE2ETest {

    @Test
    void showcaseAndVitePostAValidV1Action() {
        // Intentionally empty. A passing run would open :5001 and :3000, render a surface,
        // and POST an action that validates against renderer_to_agent.json.
    }
}
